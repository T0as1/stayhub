package stayhub.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.HotelRepository;
import stayhub.repository.ReservationRepository;
import stayhub.repository.RoomRepository;
import stayhub.repository.UserRepository;

/** Front desk and housekeeping work of one hotel (UC-17 to UC-23). It reuses the booking service, so a walk-in obeys the same rules as an online booking. */
public class FrontDeskService {
    private final AccessControl access;
    private final ReservationRepository reservations;
    private final RoomRepository rooms;
    private final UserRepository users;
    private final HotelRepository hotels;
    private final BookingService bookings;
    private final InvoiceService invoices;
    private final PaymentService payments;
    private final AuditLog audit;
    private final Clock clock;

    public FrontDeskService(AccessControl access, ReservationRepository reservations, RoomRepository rooms, UserRepository users, HotelRepository hotels, BookingService bookings, InvoiceService invoices, PaymentService payments, AuditLog audit, Clock clock) {
        this.access = access; this.reservations = reservations; this.rooms = rooms; this.users = users; this.hotels = hotels; this.bookings = bookings; this.invoices = invoices; this.payments = payments; this.audit = audit; this.clock = clock;
    }

    /** Every operation of an employee starts here: the role must allow it, and hotel staff act only on their own hotel. */
    private void require(long staffId, Permission permission, long hotelId) {
        access.requireSelf(staffId);
        User user = users.findById(staffId);
        if (user == null || !user.may(permission) || !(user instanceof HotelStaff) || !((HotelStaff) user).worksAt(hotelId)) throw new SecurityException("You are not allowed to do this for this hotel");
    }

    private Reservation find(long staffId, long reservationId) {
        Reservation reservation = reservations.findById(reservationId);
        if (reservation == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        require(staffId, Permission.FRONT_DESK, reservation.getHotelId());
        return reservation;
    }

    private Room findRoom(long staffId, long roomId) {
        Room room = rooms.findById(roomId);
        if (room == null) throw new IllegalArgumentException("Unknown room " + roomId);
        require(staffId, Permission.HOUSEKEEPING, room.getHotelId());
        return room;
    }

    private static String ref(long reservationId) { return "reservation:" + reservationId; }

    /** UC-17: every reservation that arrives, stays or leaves on the date. */
    public List<Reservation> findReservations(long hotelId, LocalDate date) {
        access.requireStaff(hotelId, Permission.FRONT_DESK);
        return reservations.findByHotel(hotelId, date);
    }

    /** UC-17: the guest of a reservation. */
    public User findGuest(Reservation reservation) {
        access.requireStaff(reservation.getHotelId(), Permission.FRONT_DESK);
        return users.findById(reservation.getGuestId());
    }

    /** UC-18: the rooms that are assigned to a reservation. */
    public List<Room> findAssignedRooms(Reservation reservation) {
        access.requireStaff(reservation.getHotelId(), Permission.FRONT_DESK);
        return reservation.getRooms().stream().map(room -> rooms.findById(room.getRoomId())).toList();
    }

    /** UC-20: the extra services that the hotel sells now. */
    public List<ExtraService> findServices(long hotelId) {
        access.requireStaff(hotelId, Permission.FRONT_DESK);
        return hotels.findServices(hotelId).stream().filter(ExtraService::isActive).toList();
    }

    /** UC-21: the room types for a walk-in with the prices of today. */
    public List<RoomType> findRoomTypes(long hotelId) {
        access.requireStaff(hotelId, Permission.FRONT_DESK);
        return hotels.findRoomTypes(hotelId, LocalDate.now(clock));
    }

    /** UC-21: the invoice that the payment of a walk-in would create. */
    public Invoice previewInvoice(long reservationId) { return bookings.previewInvoice(reservationId); }

    /** UC-17: the Confirmed reservations of the hotel that arrive on the date. */
    public List<Reservation> findArrivals(long hotelId, LocalDate date) {
        return findReservations(hotelId, date).stream().filter(r -> r.getStatus() == ReservationStatus.CONFIRMED && r.getCheckIn().equals(date)).toList();
    }

    /** UC-17: the checked-in reservations of the hotel that leave on the date. */
    public List<Reservation> findDepartures(long hotelId, LocalDate date) {
        return findReservations(hotelId, date).stream().filter(r -> r.getStatus() == ReservationStatus.CHECKED_IN && r.getCheckOut().equals(date)).toList();
    }

    /**
     * UC-18: assigns a clean room, sets the reservation to CheckedIn and the room to Occupied. The held room is kept if it is ready, otherwise
     * another clean room of the same type is used. A reservation of several rooms gets all of them, and the first one is returned.
     */
    public Room checkIn(long staffId, long reservationId) {
        Reservation reservation = find(staffId, reservationId);
        LocalDateTime now = LocalDateTime.now(clock);
        if (reservation.getStatus() != ReservationStatus.CONFIRMED) throw new IllegalStateException("Only a Confirmed reservation can be checked in");
        if (now.toLocalDate().isBefore(reservation.getCheckIn())) throw new IllegalStateException("The stay starts on " + reservation.getCheckIn());
        if (!now.toLocalDate().isBefore(reservation.getCheckOut())) throw new IllegalStateException("The stay ended on " + reservation.getCheckOut());
        List<Room> assigned = new ArrayList<>();
        for (ReservationRoom held : reservation.getRooms()) {
            Room room = rooms.findById(held.getRoomId());
            if (!room.isReadyForCheckIn()) {
                Room other = rooms.findCleanRoom(reservation.getHotelId(), room.getRoomTypeId(), reservation.getRange(), now);
                if (other == null) throw new IllegalStateException("Room " + room.getNumber() + " is not ready and no other clean room of this type is free");
                if (!reservations.replaceRoom(reservation, room.getId(), other, now)) throw new IllegalStateException("The room was taken by someone else, please try again");
                room = other;
            }
            assigned.add(room);
        }
        reservation.markCheckedIn();
        assigned.forEach(Room::markOccupied);
        if (!reservations.updateWithRooms(reservation, ReservationStatus.CONFIRMED, assigned)) throw new IllegalStateException("The reservation or the room was changed by someone else, please try again");
        audit.record(staffId, "Guest checked in", ref(reservationId));
        return assigned.get(0);
    }

    /** UC-19: the final bill with the balance that is still due. Nothing is changed. */
    public Invoice getFinalBill(long reservationId) {
        Reservation reservation = reservations.findById(reservationId);
        if (reservation == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireStaff(reservation.getHotelId(), Permission.FRONT_DESK);
        return invoices.buildFinalBill(reservationId);
    }

    /** UC-19: charges the balance if one is due, finalizes the invoice, completes the reservation and marks the room Dirty. */
    public Invoice checkOut(long staffId, long reservationId, PaymentDetails details) {
        Reservation reservation = find(staffId, reservationId);
        if (reservation.getStatus() != ReservationStatus.CHECKED_IN) throw new IllegalStateException("Only a checked-in guest can check out");
        BigDecimal balance = invoices.buildFinalBill(reservationId).getTotal();
        Payment payment = null;
        if (balance.signum() > 0) {
            if (details == null) throw new IllegalArgumentException("The balance of " + balance + " must be paid first");
            payment = payments.charge(reservationId, balance, details);
            if (payment.getStatus() == PaymentStatus.DECLINED) {
                payments.record(payment);
                throw new PaymentDeclinedException("The payment was declined, the guest is not checked out");
            }
        }
        List<Room> left = findAssignedRooms(reservation);
        reservation.markCompleted();
        left.forEach(Room::markDirty);
        boolean saved = reservations.updateWithRooms(reservation, ReservationStatus.CHECKED_IN, left);
        if (payment != null) payments.record(payment);
        if (!saved) {
            if (payment != null) payments.refund(reservationId, balance);    // a colleague was faster: return the money
            throw new IllegalStateException("The reservation was changed by someone else, please try again");
        }
        Invoice invoice = invoices.finalizeInvoice(reservationId);
        audit.record(staffId, "Guest checked out", ref(reservationId));
        return invoice;
    }

    /** UC-20: adds an extra service to the bill of a checked-in stay. */
    public Invoice addService(long staffId, long reservationId, long serviceId, int quantity) {
        Reservation reservation = find(staffId, reservationId);
        if (reservation.getStatus() != ReservationStatus.CHECKED_IN) throw new IllegalStateException("Services can be added only during the stay");
        ExtraService service = findServices(reservation.getHotelId()).stream().filter(s -> s.getId() == serviceId).findFirst().orElseThrow(() -> new IllegalArgumentException("Choose a service of the hotel"));
        invoices.addServiceLine(reservationId, service, quantity);
        audit.record(staffId, "Service added: " + service.getName(), ref(reservationId));
        return invoices.buildFinalBill(reservationId);
    }

    /** UC-21: finds or creates the guest record and holds the rooms. */
    public Reservation createWalkIn(long staffId, RegistrationForm guest, BookingRequest request) {
        require(staffId, Permission.FRONT_DESK, request.hotelId());
        AccountService.requireNameAndEmail(guest);
        User user = users.findByEmail(guest.email().trim());
        if (user == null) {
            user = users.save(new Guest(0, guest.name().trim(), guest.email().trim(), guest.phone(), "", Role.GUEST, true, null));   // no password: nobody can log in before a password reset
            audit.record(staffId, "Guest record created", "user:" + user.getId());
        }
        if (!user.may(Permission.BOOKING)) throw new IllegalArgumentException("This email belongs to an account that cannot book");
        return bookings.createReservation(user.getId(), new BookingRequest(user.getId(), request.hotelId(), request.roomTypeId(), request.quantity(), request.range(), request.guestCount(),
                request.promoCode(), request.specialRequests()), BookingSource.WALK_IN);
    }

    /** UC-21: takes the payment and confirms the walk-in reservation. */
    public Invoice confirmWalkIn(long staffId, long reservationId, PaymentDetails details) {
        if (find(staffId, reservationId).getSource() != BookingSource.WALK_IN) throw new IllegalStateException("The guest pays an online booking in the own account");
        Invoice invoice = bookings.confirmAndPay(reservationId, details);
        audit.record(staffId, "Walk-in confirmed", ref(reservationId));
        return invoice;
    }

    /** UC-22: the rooms of the hotel with their status, Dirty rooms first. */
    public List<Room> findRooms(long hotelId) {
        access.requireStaff(hotelId, Permission.HOUSEKEEPING, Permission.FRONT_DESK);
        List<CleaningStatus> order = List.of(CleaningStatus.DIRTY, CleaningStatus.CLEANING, CleaningStatus.CLEAN, CleaningStatus.OUT_OF_SERVICE);
        return rooms.findByHotel(hotelId).stream().filter(Room::isActive).sorted(Comparator.comparingInt(room -> order.indexOf(room.getCleaningStatus()))).toList();
    }

    /** UC-22: moves a room from Dirty to Cleaning or from Cleaning to Clean. */
    public void updateCleaningStatus(long staffId, long roomId, CleaningStatus status) {
        Room room = findRoom(staffId, roomId);
        CleaningStatus before = room.getCleaningStatus();
        if (status == CleaningStatus.CLEANING) room.startCleaning();
        else if (status == CleaningStatus.CLEAN) room.markClean();
        else throw new IllegalArgumentException("Housekeeping can only start or finish the cleaning");
        if (!rooms.update(room, before)) throw new IllegalStateException("The room was changed by someone else, please try again");
        audit.record(staffId, "Room " + room.getNumber() + " set to " + status, "room:" + roomId);
    }

    /** UC-23: opens a maintenance issue and puts the room out of service. */
    public MaintenanceIssue reportIssue(long staffId, long roomId, String description) {
        Room room = findRoom(staffId, roomId);
        if (description == null || description.isBlank()) throw new IllegalArgumentException("Describe the problem");
        CleaningStatus before = room.getCleaningStatus();
        room.putOutOfService();
        if (!rooms.update(room, before)) throw new IllegalStateException("The room was changed by someone else, please try again");
        MaintenanceIssue issue = rooms.saveIssue(new MaintenanceIssue(0, roomId, description.trim(), IssueStatus.OPEN, staffId, LocalDateTime.now(clock)));
        audit.record(staffId, "Maintenance issue reported", "room:" + roomId);
        return issue;
    }
}
