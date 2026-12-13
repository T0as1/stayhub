package stayhub.repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import stayhub.model.*;
import stayhub.model.HoldExpiredException;
import stayhub.model.RoomUnavailableException;
import stayhub.util.Money;

/**
 * Stores reservations together with their rooms, payments and invoice (one aggregate).
 * {@link #holdRooms} is the atomic check-and-hold that prevents overbooking.
 */
public class ReservationRepository implements Repository<Reservation> {
    private final Database db;

    public ReservationRepository(Database db) { this.db = db; }

    // ---------------------------------------------------------------- booking transaction
    /**
     * Checks availability and holds the rooms in ONE transaction (CON-1, CON-2).
     * @throws RoomUnavailableException if fewer rooms than requested are free
     */
    public Reservation holdRooms(BookingRequest request, int discountPercent, LocalDateTime now, Duration holdFor, BookingSource source) {
        return db.inTransaction(c -> {
            long minorRate; int capacity;
            try (PreparedStatement ps = c.prepareStatement("SELECT rt.capacity, " + ReservationSql.PRICE_ON + " FROM room_types rt WHERE rt.id = ? AND rt.hotel_id = ?")) {
                ps.setString(1, Sql.d(request.range().checkIn())); ps.setLong(2, request.roomTypeId()); ps.setLong(3, request.hotelId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Unknown room type " + request.roomTypeId() + " for hotel " + request.hotelId());
                    capacity = rs.getInt(1); minorRate = rs.getLong(2);
                }
            }
            if ((long) capacity * request.quantity() < request.guestCount()) throw new IllegalArgumentException("The rooms are too small for " + request.guestCount() + " guests (CON-12)");
            CancellationPolicy policy; String policyType; int freeHours, penalty;
            try (PreparedStatement ps = c.prepareStatement("SELECT status, policy_type, free_cancellation_hours, penalty_percent FROM hotels WHERE id = ?")) {
                ps.setLong(1, request.hotelId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next() || !"ACTIVE".equals(rs.getString(1))) throw new IllegalStateException("Hotel " + request.hotelId() + " is not available for booking");
                    policyType = rs.getString(2); freeHours = rs.getInt(3); penalty = rs.getInt(4);
                    policy = CancellationPolicy.of(policyType, freeHours, penalty);
                }
            }
            List<Long> roomIds = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(ReservationSql.FREE_ROOMS)) {
                ps.setLong(1, request.hotelId()); ps.setLong(2, request.roomTypeId()); ps.setString(3, Sql.ts(now));
                ps.setString(4, Sql.d(request.range().checkOut())); ps.setString(5, Sql.d(request.range().checkIn())); ps.setInt(6, request.quantity());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) roomIds.add(rs.getLong(1)); }
            }
            if (roomIds.size() < request.quantity()) throw new RoomUnavailableException("Only " + roomIds.size() + " of " + request.quantity() + " rooms are free for these dates");
            BigDecimal nightly = Money.fromMinor(minorRate);
            BigDecimal total = nightly.multiply(BigDecimal.valueOf((long) request.range().nights() * request.quantity()));
            total = total.subtract(total.multiply(BigDecimal.valueOf(discountPercent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)).setScale(2, RoundingMode.HALF_UP);
            LocalDateTime holdUntil = now.plus(holdFor);
            long id;
            try (PreparedStatement ps = c.prepareStatement(ReservationSql.INSERT_RESERVATION)) {
                ps.setLong(1, request.guestId()); ps.setLong(2, request.hotelId()); ps.setString(3, Sql.d(request.range().checkIn())); ps.setString(4, Sql.d(request.range().checkOut()));
                ps.setInt(5, request.guestCount()); ps.setString(6, Sql.ts(holdUntil)); ps.setLong(7, Money.toMinor(total)); ps.setString(8, source.name());
                ps.setString(9, policyType); ps.setInt(10, freeHours); ps.setInt(11, penalty); ps.setString(12, request.promoCode()); ps.setString(13, request.specialRequests()); ps.setString(14, Sql.ts(now));
                ps.executeUpdate();
            }
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) { rs.next(); id = rs.getLong(1); }
            for (long roomId : roomIds) {
                try (PreparedStatement ps = c.prepareStatement(ReservationSql.INSERT_RESERVATION_ROOM)) {
                    ps.setLong(1, id); ps.setLong(2, roomId); ps.setLong(3, minorRate); ps.executeUpdate();
                }
            }
            return load(c, id);
        });
    }

    /**
     * Confirms a held reservation and stores its payment and invoice atomically.
     * @throws HoldExpiredException if the hold ran out before the confirmation
     */
    public Invoice confirmWithPaymentAndInvoice(long reservationId, Payment payment, Invoice invoice, LocalDateTime now) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(ReservationSql.CONFIRM_IF_HELD)) {
                ps.setLong(1, reservationId); ps.setString(2, Sql.ts(now));
                if (ps.executeUpdate() != 1) throw new HoldExpiredException("The hold of reservation " + reservationId + " is no longer valid");
            }
            insertPayment(c, payment);
            return insertInvoice(c, invoice);
        });
    }

    // ---------------------------------------------------------------- Repository<Reservation>
    @Override public Reservation findById(long id) { return db.query(c -> load(c, id)); }

    @Override public Reservation save(Reservation reservation) { throw new UnsupportedOperationException("Reservations are created by holdRooms"); }

    /** Updates the status (and hold) only if the stored status is still the expected one, so two actors cannot both change it. */
    public boolean update(Reservation reservation, ReservationStatus expected) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE reservations SET status = ?, hold_expires_at = ?, total_minor = ? WHERE id = ? AND status = ?")) {
                ps.setString(1, reservation.getStatus().name()); ps.setString(2, Sql.ts(reservation.getHoldExpiresAt())); ps.setLong(3, Money.toMinor(reservation.getTotalPrice()));
                ps.setLong(4, reservation.getId()); ps.setString(5, expected.name());
                return ps.executeUpdate() == 1;
            }
        });
    }

    // ---------------------------------------------------------------- queries used by the jobs and services
    public List<Reservation> findExpiredHolds(LocalDateTime now) {
        return findAll("SELECT id FROM reservations WHERE status = 'PENDING' AND hold_expires_at <= ?", Sql.ts(now));
    }
    public List<Reservation> findArriving(LocalDate date) {
        return findAll("SELECT id FROM reservations WHERE status = 'CONFIRMED' AND check_in = ?", Sql.d(date));
    }
    /** Confirmed reservations whose check-in day has come but who are not checked in. */
    public List<Reservation> findUnarrived(LocalDate checkInDay) {
        return findAll("SELECT id FROM reservations WHERE status = 'CONFIRMED' AND check_in <= ?", Sql.d(checkInDay));
    }
    public List<Reservation> findByGuest(long guestId) {
        return findAll("SELECT id FROM reservations WHERE guest_id = ? ORDER BY id DESC", String.valueOf(guestId));
    }
    public List<Reservation> findOverlapping(long roomId, DateRange range, LocalDateTime now) {
        return db.query(c -> {
            List<Reservation> out = new ArrayList<>();
            String sql = "SELECT r.id FROM reservations r JOIN reservation_rooms rr ON rr.reservation_id = r.id WHERE rr.room_id = ? "
                       + "AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN') AND (r.status <> 'PENDING' OR r.hold_expires_at > ?) AND r.check_in < ? AND r.check_out > ?";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setLong(1, roomId); ps.setString(2, Sql.ts(now)); ps.setString(3, Sql.d(range.checkOut())); ps.setString(4, Sql.d(range.checkIn()));
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(load(c, rs.getLong(1))); }
            }
            return out;
        });
    }

    // ---------------------------------------------------------------- payments and invoices
    public Payment savePayment(Payment payment) { return db.inTransaction(c -> insertPayment(c, payment)); }

    public List<Payment> findPayments(long reservationId) {
        return db.query(c -> {
            List<Payment> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, reservation_id, amount_minor, method, type, status, paid_at, gateway_ref FROM payments WHERE reservation_id = ? ORDER BY id")) {
                ps.setLong(1, reservationId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Payment(rs.getLong(1), rs.getLong(2), Money.fromMinor(rs.getLong(3)), rs.getString(4), PaymentType.valueOf(rs.getString(5)),
                            PaymentStatus.valueOf(rs.getString(6)), Sql.ts(rs.getString(7)), rs.getString(8)));
                }
            }
            return out;
        });
    }

    public Invoice findInvoice(long reservationId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT id, tax_minor, total_minor, finalized FROM invoices WHERE reservation_id = ?")) {
                ps.setLong(1, reservationId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    long invoiceId = rs.getLong(1);
                    List<InvoiceLine> lines = new ArrayList<>();
                    try (PreparedStatement l = c.prepareStatement("SELECT description, amount_minor FROM invoice_lines WHERE invoice_id = ? ORDER BY id")) {
                        l.setLong(1, invoiceId);
                        try (ResultSet lr = l.executeQuery()) { while (lr.next()) lines.add(new InvoiceLine(lr.getString(1), Money.fromMinor(lr.getLong(2)))); }
                    }
                    return new Invoice(invoiceId, reservationId, lines, Money.fromMinor(rs.getLong(2)), Money.fromMinor(rs.getLong(3)), rs.getInt(4) == 1);
                }
            }
        });
    }

    // ---------------------------------------------------------------- helpers
    private List<Reservation> findAll(String sql, String param) {
        return db.query(c -> {
            List<Reservation> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                if (sql.contains("?")) ps.setString(1, param);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(load(c, rs.getLong(1))); }
            }
            return out;
        });
    }

    private Payment insertPayment(Connection c, Payment p) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO payments (reservation_id, amount_minor, method, type, status, paid_at, gateway_ref) VALUES (?,?,?,?,?,?,?)")) {
            ps.setLong(1, p.getReservationId()); ps.setLong(2, Money.toMinor(p.getAmount())); ps.setString(3, p.getMethod()); ps.setString(4, p.getType().name());
            ps.setString(5, p.getStatus().name()); ps.setString(6, Sql.ts(p.getPaidAt())); ps.setString(7, p.getGatewayRef());
            ps.executeUpdate();
        }
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) { rs.next(); p.setId(rs.getLong(1)); }
        return p;
    }

    private Invoice insertInvoice(Connection c, Invoice inv) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO invoices (reservation_id, tax_minor, total_minor, finalized) VALUES (?,?,?,?)")) {
            ps.setLong(1, inv.getReservationId()); ps.setLong(2, Money.toMinor(inv.getTaxAmount())); ps.setLong(3, Money.toMinor(inv.getTotal())); ps.setInt(4, inv.isFinalized() ? 1 : 0);
            ps.executeUpdate();
        }
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) { rs.next(); inv.setId(rs.getLong(1)); }
        insertLines(c, inv);
        return inv;
    }

    private void insertLines(Connection c, Invoice inv) throws SQLException {
        for (InvoiceLine line : inv.getLines()) {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO invoice_lines (invoice_id, description, amount_minor) VALUES (?,?,?)")) {
                ps.setLong(1, inv.getId()); ps.setString(2, line.getDescription()); ps.setLong(3, Money.toMinor(line.getAmount())); ps.executeUpdate();
            }
        }
    }

    private Reservation load(Connection c, long id) throws SQLException {
        Reservation r;
        try (PreparedStatement ps = c.prepareStatement("SELECT guest_id, hotel_id, check_in, check_out, guest_count, status, hold_expires_at, total_minor, source, policy_type, "
                + "free_cancellation_hours, penalty_percent, promo_code, special_requests FROM reservations WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                r = new Reservation(id, rs.getLong(1), rs.getLong(2), new DateRange(Sql.d(rs.getString(3)), Sql.d(rs.getString(4))), rs.getInt(5), ReservationStatus.valueOf(rs.getString(6)),
                        Sql.ts(rs.getString(7)), Money.fromMinor(rs.getLong(8)), BookingSource.valueOf(rs.getString(9)), CancellationPolicy.of(rs.getString(10), rs.getInt(11), rs.getInt(12)),
                        rs.getString(13), rs.getString(14));
            }
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT room_id, nightly_rate_minor FROM reservation_rooms WHERE reservation_id = ? ORDER BY room_id")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) r.addRoom(rs.getLong(1), Money.fromMinor(rs.getLong(2))); }
        }
        return r;
    }

    /** UC-10: checks the new dates or room type and moves the reservation in one transaction. */
    public Reservation applyChange(long reservationId, ChangeRequest change, BigDecimal newTotal, LocalDateTime now) {
        return db.inTransaction(c -> {
            Reservation current = load(c, reservationId);
            if (current == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
            if (current.getStatus() != ReservationStatus.CONFIRMED) throw new IllegalStateException("Only a Confirmed reservation can be modified");
            if (newTotal.compareTo(current.getTotalPrice()) < 0) throw new IllegalStateException("The reservation was changed by someone else, please try again");
            int quantity = current.getRooms().size();
            List<Long> roomIds = freeRoomsForChange(c, current, change, now);
            if (roomIds.size() < quantity) throw new RoomUnavailableException("Only " + roomIds.size() + " of " + quantity + " rooms are free for these dates");
            long minorRate;                                                  // the agreed rate stays if the room type and the check-in day stay
            try (PreparedStatement ps = c.prepareStatement("SELECT CASE WHEN ro.room_type_id = rt.id AND ? THEN rr.nightly_rate_minor ELSE " + ReservationSql.PRICE_ON + " END "
                    + "FROM reservation_rooms rr JOIN rooms ro ON ro.id = rr.room_id JOIN room_types rt ON rt.id = ? WHERE rr.reservation_id = ?")) {
                ps.setInt(1, change.newRange().checkIn().equals(current.getCheckIn()) ? 1 : 0); ps.setString(2, Sql.d(change.newRange().checkIn()));
                ps.setLong(3, change.newRoomTypeId()); ps.setLong(4, reservationId);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); minorRate = rs.getLong(1); }
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE reservations SET check_in = ?, check_out = ?, total_minor = ? WHERE id = ?")) {
                ps.setString(1, Sql.d(change.newRange().checkIn())); ps.setString(2, Sql.d(change.newRange().checkOut())); ps.setLong(3, Money.toMinor(newTotal)); ps.setLong(4, reservationId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM reservation_rooms WHERE reservation_id = ?")) { ps.setLong(1, reservationId); ps.executeUpdate(); }
            for (long roomId : roomIds) {
                try (PreparedStatement ps = c.prepareStatement(ReservationSql.INSERT_RESERVATION_ROOM)) {
                    ps.setLong(1, reservationId); ps.setLong(2, roomId); ps.setLong(3, minorRate); ps.executeUpdate();
                }
            }
            return load(c, reservationId);
        });
    }

    /** UC-10: true if the change is possible at this moment. Only {@link #applyChange} decides, because another guest may be faster. */
    public boolean hasRoomsFor(Reservation reservation, ChangeRequest change, LocalDateTime now) {
        return db.query(c -> freeRoomsForChange(c, reservation, change, now)).size() >= reservation.getRooms().size();
    }

    private List<Long> freeRoomsForChange(Connection c, Reservation reservation, ChangeRequest change, LocalDateTime now) throws SQLException {
        List<Long> roomIds = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(ReservationSql.FREE_ROOMS_FOR_CHANGE)) {
            ps.setLong(1, reservation.getHotelId()); ps.setLong(2, change.newRoomTypeId()); ps.setString(3, Sql.ts(now));
            ps.setString(4, Sql.d(change.newRange().checkOut())); ps.setString(5, Sql.d(change.newRange().checkIn()));
            ps.setLong(6, reservation.getId()); ps.setLong(7, reservation.getId()); ps.setInt(8, reservation.getRooms().size());
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) roomIds.add(rs.getLong(1)); }
        }
        return roomIds;
    }

    /** UC-17: the reservations of a hotel that arrive, stay or leave on the date. */
    public List<Reservation> findByHotel(long hotelId, LocalDate date) {
        return db.query(c -> {
            List<Reservation> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM reservations WHERE hotel_id = ? AND check_in <= ? AND check_out >= ? ORDER BY id")) {
                ps.setLong(1, hotelId); ps.setString(2, Sql.d(date)); ps.setString(3, Sql.d(date));
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(load(c, rs.getLong(1))); }
            }
            return out;
        });
    }

    /**
     * UC-18 and UC-19: saves the new status of a reservation and of its rooms in one transaction, so a guest is never checked in without a room.
     * A check-in needs clean, empty rooms and a check-out needs occupied rooms. False if somebody else changed one of them first.
     */
    public boolean updateWithRooms(Reservation reservation, ReservationStatus expected, List<Room> rooms) {
        boolean checkIn = reservation.getStatus() == ReservationStatus.CHECKED_IN;
        try {
            return db.inTransaction(c -> {
                try (PreparedStatement ps = c.prepareStatement("UPDATE reservations SET status = ? WHERE id = ? AND status = ?")) {
                    ps.setString(1, reservation.getStatus().name()); ps.setLong(2, reservation.getId()); ps.setString(3, expected.name());
                    if (ps.executeUpdate() != 1) throw new StaleDataException();
                }
                for (Room room : rooms) {
                    try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET cleaning_status = ?, occupied = ? WHERE id = ? AND active = 1 AND " + (checkIn ? "occupied = 0 AND cleaning_status = 'CLEAN'" : "occupied = 1"))) {
                        ps.setString(1, room.getCleaningStatus().name()); ps.setInt(2, room.isOccupied() ? 1 : 0); ps.setLong(3, room.getId());
                        if (ps.executeUpdate() != 1) throw new StaleDataException();
                    }
                }
                return true;
            });
        } catch (StaleDataException changed) { return false; }
    }

    /** Rolls back {@link #updateWithRooms}. */
    private static final class StaleDataException extends RuntimeException { private static final long serialVersionUID = 1L; }

    /** UC-18: gives a reservation another room of the same type, if no other reservation needs that room during the stay. */
    public boolean replaceRoom(Reservation reservation, long oldRoomId, Room newRoom, LocalDateTime now) {
        return db.inTransaction(c -> {
            boolean free = false;
            try (PreparedStatement ps = c.prepareStatement(ReservationSql.FREE_ROOMS)) {
                ps.setLong(1, newRoom.getHotelId()); ps.setLong(2, newRoom.getRoomTypeId()); ps.setString(3, Sql.ts(now));
                ps.setString(4, Sql.d(reservation.getCheckOut())); ps.setString(5, Sql.d(reservation.getCheckIn())); ps.setInt(6, Integer.MAX_VALUE);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) free |= rs.getLong(1) == newRoom.getId(); }
            }
            if (!free) return false;
            try (PreparedStatement ps = c.prepareStatement("UPDATE reservation_rooms SET room_id = ? WHERE reservation_id = ? AND room_id = ?")) {
                ps.setLong(1, newRoom.getId()); ps.setLong(2, reservation.getId()); ps.setLong(3, oldRoomId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** UC-29 and UC-35: the reservations of a hotel, or of all hotels if the id is 0, with at least one night in the period. */
    public List<Reservation> findByPeriod(long hotelId, DateRange period) {
        return db.query(c -> {
            List<Reservation> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM reservations WHERE (? = 0 OR hotel_id = ?) AND check_in < ? AND check_out > ? ORDER BY id")) {
                ps.setLong(1, hotelId); ps.setLong(2, hotelId); ps.setString(3, Sql.d(period.checkOut())); ps.setString(4, Sql.d(period.checkIn()));
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(load(c, rs.getLong(1))); }
            }
            return out;
        });
    }

    /** UC-19 and UC-20: stores the lines, the total and the finalized flag of an invoice. */
    public Invoice saveInvoice(Invoice invoice) {
        return db.inTransaction(c -> {
            if (invoice.getId() == 0) return insertInvoice(c, invoice);
            try (PreparedStatement ps = c.prepareStatement("UPDATE invoices SET tax_minor = ?, total_minor = ?, finalized = ? WHERE id = ? AND finalized = 0")) {
                ps.setLong(1, Money.toMinor(invoice.getTaxAmount())); ps.setLong(2, Money.toMinor(invoice.getTotal())); ps.setInt(3, invoice.isFinalized() ? 1 : 0); ps.setLong(4, invoice.getId());
                if (ps.executeUpdate() != 1) throw new IllegalStateException("Invoice is finalized");
            }
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM invoice_lines WHERE invoice_id = ?")) { ps.setLong(1, invoice.getId()); ps.executeUpdate(); }
            insertLines(c, invoice);
            return invoice;
        });
    }

    /** UC-11 and UC-39: adds a refund to an invoice and lowers its total. This is the only change that a finalized invoice allows. */
    public void addRefundLine(long reservationId, String description, BigDecimal amount) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO invoice_lines (invoice_id, description, amount_minor) SELECT id, ?, ? FROM invoices WHERE reservation_id = ?")) {
                ps.setString(1, description); ps.setLong(2, -Money.toMinor(amount)); ps.setLong(3, reservationId);
                if (ps.executeUpdate() != 1) throw new IllegalStateException("Reservation " + reservationId + " has no invoice");
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE invoices SET total_minor = total_minor - ? WHERE reservation_id = ?")) {
                ps.setLong(1, Money.toMinor(amount)); ps.setLong(2, reservationId);
                return ps.executeUpdate();
            }
        });
    }

    /** UC-38 and UC-39: saves the agent, the status and the reply only if nobody changed the status first. */
    public boolean updateComplaint(Complaint complaint, ComplaintStatus expected) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE complaints SET agent_id = ?, status = ?, resolution = ? WHERE id = ? AND status = ?")) {
                setAgent(ps, 1, complaint.getAgentId()); ps.setString(2, complaint.getStatus().name()); ps.setString(3, complaint.getResolution()); ps.setLong(4, complaint.getId()); ps.setString(5, expected.name());
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** UC-37 to UC-39: inserts or updates a complaint. */
    public Complaint saveComplaint(Complaint complaint) {
        return db.inTransaction(c -> {
            if (complaint.getId() != 0) {
                try (PreparedStatement ps = c.prepareStatement("UPDATE complaints SET agent_id = ?, status = ?, resolution = ? WHERE id = ?")) {
                    setAgent(ps, 1, complaint.getAgentId()); ps.setString(2, complaint.getStatus().name()); ps.setString(3, complaint.getResolution()); ps.setLong(4, complaint.getId());
                    ps.executeUpdate();
                }
                return complaint;
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO complaints (reservation_id, guest_id, agent_id, text, status, resolution, created_at) VALUES (?,?,?,?,?,?,?)")) {
                ps.setLong(1, complaint.getReservationId()); ps.setLong(2, complaint.getGuestId()); setAgent(ps, 3, complaint.getAgentId()); ps.setString(4, complaint.getText());
                ps.setString(5, complaint.getStatus().name()); ps.setString(6, complaint.getResolution()); ps.setString(7, Sql.ts(complaint.getCreatedAt()));
                ps.executeUpdate();
            }
            return loadComplaint(c, "id = last_insert_rowid()", null);
        });
    }

    private static void setAgent(PreparedStatement ps, int index, long agentId) throws SQLException {
        if (agentId == 0) ps.setNull(index, java.sql.Types.INTEGER); else ps.setLong(index, agentId);
    }

    /** The newest complaint that matches the condition, or null. */
    private static Complaint loadComplaint(Connection c, String where, Long param) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id, reservation_id, guest_id, agent_id, text, status, resolution, created_at FROM complaints WHERE " + where + " ORDER BY id DESC LIMIT 1")) {
            if (param != null) ps.setLong(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Complaint(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getString(5), ComplaintStatus.valueOf(rs.getString(6)), rs.getString(7), Sql.ts(rs.getString(8))) : null;
            }
        }
    }

    /** UC-38: one complaint. */
    public Complaint findComplaint(long complaintId) { return db.query(c -> loadComplaint(c, "id = ?", complaintId)); }

    /** UC-37: the newest complaint of a reservation, or null. */
    public Complaint findComplaintOf(long reservationId) { return db.query(c -> loadComplaint(c, "reservation_id = ?", reservationId)); }

    /** UC-38: the complaints assigned to an agent that are not Closed, oldest first. If the id is 0, the complaints without an agent. */
    public List<Complaint> findComplaints(long agentId) {
        return db.query(c -> {
            List<Complaint> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM complaints WHERE COALESCE(agent_id, 0) = ? AND status <> 'CLOSED' ORDER BY id")) {
                ps.setLong(1, agentId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(loadComplaint(c, "id = ?", rs.getLong(1))); }
            }
            return out;
        });
    }

    /** UC-37: the id of the active support agent with the fewest open complaints, or 0. */
    public long findLeastBusyAgent() {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT u.id FROM users u LEFT JOIN complaints co ON co.agent_id = u.id AND co.status <> 'CLOSED' "
                    + "WHERE u.role = 'SUPPORT' AND u.active = 1 GROUP BY u.id ORDER BY COUNT(co.id), u.id LIMIT 1"); ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        });
    }
}
