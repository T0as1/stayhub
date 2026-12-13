package stayhub.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.HotelRepository;
import stayhub.repository.ReservationRepository;

/**
 * Facade over the booking steps (Figure 10.7): hold, pay, confirm, cancel. The screens call only this class,
 * and it coordinates the repository, the payment service, the invoice service and the notifications.
 */
public class BookingService {
    public static final Duration HOLD = Duration.ofMinutes(10);   // CR-11

    private final AccessControl access;
    private final ReservationRepository reservations;
    private final HotelRepository hotels;
    private final PaymentService payments;
    private final InvoiceService invoices;
    private final NotificationService notifier;
    private final AuditLog audit;
    private final Clock clock;

    public BookingService(AccessControl access, ReservationRepository reservations, HotelRepository hotels, PaymentService payments, InvoiceService invoices,
                          NotificationService notifier, AuditLog audit, Clock clock) {
        this.access = access; this.reservations = reservations; this.hotels = hotels; this.payments = payments; this.invoices = invoices; this.notifier = notifier; this.audit = audit; this.clock = clock;
    }

    /** UC-08 steps 1-3: checks availability and holds the rooms atomically. */
    public Reservation createReservation(long guestId, BookingRequest request) { return createReservation(guestId, request, BookingSource.ONLINE); }

    public Reservation createReservation(long guestId, BookingRequest request, BookingSource source) {
        if (source == BookingSource.WALK_IN) access.requireStaff(request.hotelId(), Permission.FRONT_DESK); else access.requireGuest(guestId);
        if (guestId != request.guestId()) throw new IllegalArgumentException("The request belongs to another guest");
        LocalDateTime now = LocalDateTime.now(clock);
        if (request.range().checkIn().isBefore(now.toLocalDate())) throw new IllegalArgumentException("The check-in date is in the past (CON-12)");
        int discount = 0;
        if (request.promoCode() != null && !request.promoCode().isBlank()) {
            Promotion promo = hotels.findPromotion(request.hotelId(), request.promoCode(), now.toLocalDate());
            if (promo == null) throw new IllegalArgumentException("Invalid or expired promotion code (CR-14)");
            discount = promo.getDiscountPercent();
        }
        Reservation held = reservations.holdRooms(request, discount, now, HOLD, source);
        audit.record(guestId, "Reservation held", ref(held.getId()));
        return held;
    }

    /**
     * UC-08 steps 4-6 and UC-09: builds the invoice, charges the invoice total, and confirms the reservation.
     * @throws HoldExpiredException if the hold ran out, PaymentDeclinedException if the gateway declines
     */
    public Invoice confirmAndPay(long reservationId, PaymentDetails details) {
        LocalDateTime now = LocalDateTime.now(clock);
        Reservation r = reservations.findById(reservationId);
        if (r == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuestOrDesk(r.getGuestId(), r.getHotelId());
        if (!r.isHoldValid(now)) {
            if (r.getStatus() == ReservationStatus.PENDING) { r.expire(); reservations.update(r, ReservationStatus.PENDING); }
            throw new HoldExpiredException("The hold of reservation " + reservationId + " has expired");
        }
        Invoice invoice = invoices.buildInvoice(r);
        Payment payment = payments.charge(r.getId(), invoice.getTotal(), details);
        if (payment.getStatus() == PaymentStatus.DECLINED) {
            payments.record(payment);
            r.cancel(now);                                                   // releasing the hold cancels a Pending reservation (Figure 8.2)
            reservations.update(r, ReservationStatus.PENDING);
            audit.record(r.getGuestId(), "Payment declined, hold released", ref(reservationId));
            throw new PaymentDeclinedException("The payment was declined, the hold was released");
        }
        try {
            reservations.confirmWithPaymentAndInvoice(reservationId, payment, invoice, now);
        } catch (HoldExpiredException late) {
            payments.record(payment);                                        // money was taken but the room is gone: return it
            payments.refund(reservationId, invoice.getTotal());
            throw late;
        }
        audit.record(r.getGuestId(), "Reservation confirmed and paid", ref(reservationId));
        notifier.sendConfirmation(reservations.findById(reservationId));
        return invoice;
    }

    /** UC-11 step 2: the refund that the policy gives now. Nothing is changed. */
    public BigDecimal quoteRefund(long reservationId) {
        Reservation r = reservations.findById(reservationId);
        if (r == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuest(r.getGuestId());
        if (r.getStatus() == ReservationStatus.PENDING) return BigDecimal.ZERO.setScale(2);
        if (r.getStatus() != ReservationStatus.CONFIRMED) throw new IllegalStateException("Only a Pending or Confirmed reservation can be cancelled");
        return amountToReturn(r, r.getPolicy().calculateRefund(r, LocalDateTime.now(clock)));
    }

    /** The money that goes back to the guest. The policy decides the share of the room price, and the same share of the tax is returned. */
    private BigDecimal amountToReturn(Reservation r, BigDecimal policyRefund) {
        Invoice invoice = reservations.findInvoice(r.getId());
        BigDecimal paid = invoice == null ? r.getTotalPrice() : invoice.getTotal();
        if (r.getTotalPrice().signum() == 0) return BigDecimal.ZERO.setScale(2);
        return paid.multiply(policyRefund).divide(r.getTotalPrice(), 2, java.math.RoundingMode.HALF_UP);
    }

    /** UC-11: cancels a confirmed reservation before check-in and refunds what the policy allows. Returns the amount that goes back to the guest. */
    public BigDecimal cancelReservation(long reservationId) {
        LocalDateTime now = LocalDateTime.now(clock);
        Reservation r = reservations.findById(reservationId);
        if (r == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuest(r.getGuestId());
        if (r.getStatus() != ReservationStatus.CONFIRMED && r.getStatus() != ReservationStatus.PENDING) throw new IllegalStateException("Only a Pending or Confirmed reservation can be cancelled");
        boolean wasConfirmed = r.getStatus() == ReservationStatus.CONFIRMED;
        ReservationStatus before = r.getStatus();
        BigDecimal policyRefund = r.cancel(now);
        if (!reservations.update(r, before)) throw new IllegalStateException("The reservation was changed by someone else, please try again");
        BigDecimal refund = wasConfirmed ? amountToReturn(r, policyRefund) : BigDecimal.ZERO.setScale(2);
        if (refund.signum() > 0 && payments.refund(reservationId, refund).getStatus() == PaymentStatus.APPROVED) invoices.recordRefund(reservationId, "after cancellation", refund);
        audit.record(r.getGuestId(), "Reservation cancelled", ref(reservationId));
        notifier.sendCancellationNotice(r);
        return refund;
    }

    /** UC-10: the difference between the new total and the amount paid. Nothing is changed. */
    public BigDecimal quoteChange(long reservationId, ChangeRequest change) {
        Reservation changed = priceChange(reservationId, change);
        if (!reservations.hasRoomsFor(changed, change, LocalDateTime.now(clock))) throw new RoomUnavailableException("Not enough rooms are free for this change");
        return amountDue(changed);
    }

    /** The reservation as it would be after the change. The agreed rate stays if the room type and the check-in day stay, and the promotion still counts. */
    private Reservation priceChange(long reservationId, ChangeRequest change) {
        Reservation r = reservations.findById(reservationId);
        if (r == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuest(r.getGuestId());
        if (r.getStatus() != ReservationStatus.CONFIRMED) throw new IllegalStateException("Only a Confirmed reservation can be modified");
        if (change.newRange().checkIn().isBefore(LocalDate.now(clock))) throw new IllegalArgumentException("The check-in date is in the past (CON-12)");
        RoomType type = hotels.findRoomTypes(r.getHotelId(), change.newRange().checkIn()).stream().filter(t -> t.getId() == change.newRoomTypeId()).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown room type " + change.newRoomTypeId()));
        boolean sameType = findRoomType(r).getId() == type.getId();
        if (sameType && change.newRange().equals(r.getRange())) throw new IllegalArgumentException("Choose other dates or another room type");
        int quantity = r.getRooms().size();
        if ((long) type.getCapacity() * quantity < r.getGuestCount()) throw new IllegalArgumentException("The rooms are too small for " + r.getGuestCount() + " guests (CON-12)");

        BigDecimal hundred = BigDecimal.valueOf(100);
        BigDecimal oldGross = r.getRooms().stream().map(room -> room.subtotal(r.nights())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discountPercent = oldGross.subtract(r.getTotalPrice()).multiply(hundred).divide(oldGross, 0, RoundingMode.HALF_UP);
        boolean sameRate = sameType && change.newRange().checkIn().equals(r.getCheckIn());
        BigDecimal rate = sameRate ? r.getRooms().get(0).getNightlyRate() : type.getBasePrice();
        BigDecimal gross = rate.multiply(BigDecimal.valueOf((long) change.newRange().nights() * quantity));
        BigDecimal total = gross.subtract(gross.multiply(discountPercent).divide(hundred, 2, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP);
        if (total.compareTo(r.getTotalPrice()) < 0) throw new IllegalStateException("This change lowers the total. Please cancel the reservation and book again.");

        Reservation changed = new Reservation(r.getId(), r.getGuestId(), r.getHotelId(), change.newRange(), r.getGuestCount(), r.getStatus(), null, total, r.getSource(), r.getPolicy(), r.getPromoCode(), r.getSpecialRequests());
        r.getRooms().forEach(room -> changed.addRoom(room.getRoomId(), rate));
        return changed;
    }

    /** The new invoice total minus the money that was already paid, never below zero. */
    private BigDecimal amountDue(Reservation changed) {
        return invoices.rebuildInvoice(changed).getTotal().subtract(invoices.amountPaid(changed.getId())).max(BigDecimal.ZERO.setScale(2));
    }

    /** UC-10: applies an available change that does not lower the total and charges any increase. */
    public Reservation modifyReservation(long reservationId, ChangeRequest change, PaymentDetails details) {
        BigDecimal difference = quoteChange(reservationId, change);
        BigDecimal newTotal = priceChange(reservationId, change).getTotalPrice();
        Payment payment = null;
        if (difference.signum() > 0) {
            payment = payments.charge(reservationId, difference, details);
            if (payment.getStatus() == PaymentStatus.DECLINED) {
                payments.record(payment);
                throw new PaymentDeclinedException("The payment was declined, the reservation was not changed");
            }
        }
        Reservation changed;
        try {
            changed = reservations.applyChange(reservationId, change, newTotal, LocalDateTime.now(clock));
        } catch (RuntimeException late) {
            if (payment != null) { payments.record(payment); payments.refund(reservationId, difference); }   // another guest was faster: return the money
            throw late;
        }
        if (payment != null) payments.record(payment);
        reservations.saveInvoice(invoices.rebuildInvoice(changed));
        audit.record(changed.getGuestId(), "Reservation modified", ref(reservationId));
        notifier.sendModificationNotice(changed);
        return changed;
    }

    /** UC-13: stores the review of a Completed stay. */
    public Review writeReview(Guest guest, long reservationId, int rating, String comment) {
        access.requireGuest(guest.getId());
        if (!guest.may(Permission.BOOKING)) throw new SecurityException("You are not allowed to write a review");
        Reservation r = reservations.findById(reservationId);
        if (r == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        Review review = guest.writeReview(r, rating, comment);
        if (hotels.findReviews(r.getHotelId()).stream().anyMatch(earlier -> earlier.getReservationId() == reservationId)) throw new IllegalStateException("This stay already has a review");
        review = hotels.saveReview(review);
        audit.record(guest.getId(), "Review written", "review:" + review.getId());
        return review;
    }

    /** UC-07: the reservations of a guest, newest first. */
    public List<Reservation> findReservations(long guestId) {
        access.requireGuest(guestId);
        return reservations.findByGuest(guestId);
    }

    /** UC-12: the invoice of a reservation, or null while the reservation is still Pending. */
    public Invoice findInvoice(long reservationId) { return reservations.findInvoice(findForGuestOrDesk(reservationId).getId()); }

    /** UC-08: the invoice that {@link #confirmAndPay} would create, for the booking summary. Nothing is stored. */
    public Invoice previewInvoice(long reservationId) { return invoices.buildInvoice(findForGuestOrDesk(reservationId)); }

    private Reservation findForGuestOrDesk(long reservationId) {
        Reservation reservation = reservations.findById(reservationId);
        if (reservation == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuestOrDesk(reservation.getGuestId(), reservation.getHotelId());
        return reservation;
    }

    /** UC-07: the hotel of a reservation, also when it is no longer open for booking. */
    public Hotel findHotel(long hotelId) { return hotels.findById(hotelId); }

    /** UC-10: the room types that a reservation of the hotel can change to. */
    public List<RoomType> findRoomTypes(long hotelId) { return hotels.findRoomTypes(hotelId); }

    /** UC-07: the room type of a reservation. All its rooms have the same type. */
    public RoomType findRoomType(Reservation reservation) { return hotels.findRoomTypeOf(reservation.getRooms().get(0).getRoomId()); }

    private static String ref(long reservationId) { return "reservation:" + reservationId; }
}
