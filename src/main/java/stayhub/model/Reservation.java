package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A booking of one or more rooms of one hotel (Figure 10.4). It enforces the legal status changes of
 * Figure 8.2 and stores the cancellation policy that applied when it was booked.
 */
public class Reservation {
    private long id;
    private final long guestId;
    private final long hotelId;
    private DateRange range;
    private final int guestCount;
    private ReservationStatus status;
    private LocalDateTime holdExpiresAt;
    private BigDecimal totalPrice;
    private final BookingSource source;
    private final CancellationPolicy policy;
    private final String promoCode;
    private final String specialRequests;
    private final List<ReservationRoom> rooms = new ArrayList<>();

    public Reservation(long id, long guestId, long hotelId, DateRange range, int guestCount, ReservationStatus status, LocalDateTime holdExpiresAt,
                       BigDecimal totalPrice, BookingSource source, CancellationPolicy policy, String promoCode, String specialRequests) {
        this.id = id; this.guestId = guestId; this.hotelId = hotelId; this.range = range; this.guestCount = guestCount; this.status = status;
        this.holdExpiresAt = holdExpiresAt; this.totalPrice = totalPrice; this.source = source; this.policy = policy;
        this.promoCode = promoCode; this.specialRequests = specialRequests;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getGuestId() { return guestId; }
    public long getHotelId() { return hotelId; }
    public DateRange getRange() { return range; }
    public java.time.LocalDate getCheckIn() { return range.checkIn(); }
    public java.time.LocalDate getCheckOut() { return range.checkOut(); }
    public int getGuestCount() { return guestCount; }
    public ReservationStatus getStatus() { return status; }
    public LocalDateTime getHoldExpiresAt() { return holdExpiresAt; }
    public BigDecimal getTotalPrice() { return totalPrice; }
    public BookingSource getSource() { return source; }
    public CancellationPolicy getPolicy() { return policy; }
    public String getPromoCode() { return promoCode; }
    public String getSpecialRequests() { return specialRequests; }
    public List<ReservationRoom> getRooms() { return Collections.unmodifiableList(rooms); }

    public int nights() { return range.nights(); }
    public boolean overlaps(DateRange other) { return range.overlaps(other); }
    public void addRoom(long roomId, BigDecimal nightlyRate) { rooms.add(new ReservationRoom(roomId, nightlyRate)); }
    public boolean isHoldValid(LocalDateTime now) { return status == ReservationStatus.PENDING && holdExpiresAt != null && now.isBefore(holdExpiresAt); }

    private void moveTo(ReservationStatus next) {
        if (!status.canTransitionTo(next)) throw new IllegalStateException("Reservation " + id + " cannot change from " + status + " to " + next);
        status = next;
    }

    public void confirm() { moveTo(ReservationStatus.CONFIRMED); holdExpiresAt = null; }
    public void markCheckedIn() { moveTo(ReservationStatus.CHECKED_IN); }
    public void markCompleted() { moveTo(ReservationStatus.COMPLETED); }
    public void expire() { moveTo(ReservationStatus.EXPIRED); }
    public void markNoShow() { moveTo(ReservationStatus.NO_SHOW); }
    /** Cancels the reservation and returns the refund the policy allows. */
    public BigDecimal cancel(LocalDateTime now) {
        BigDecimal refund = status == ReservationStatus.PENDING ? BigDecimal.ZERO.setScale(2) : policy.calculateRefund(this, now);
        moveTo(ReservationStatus.CANCELLED);
        return refund;
    }
}
