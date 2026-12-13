package stayhub.repository;

/** SQL of the booking transaction, kept in one place so that it can be reviewed and tested on its own. */
public final class ReservationSql {
    private ReservationSql() { }

    /**
     * Free rooms of a room type for a stay. A room is free when no active reservation overlaps the stay.
     * A Pending reservation only blocks the room while its hold is valid.
     * Parameters: hotelId, roomTypeId, now (hold check), checkOut, checkIn, limit.
     */
    public static final String FREE_ROOMS = freeRooms("", "");

    /**
     * The same rule for a reservation that is being changed: its own rooms do not block it, and they are kept if possible (UC-10).
     * Parameters: hotelId, roomTypeId, now (hold check), checkOut, checkIn, reservationId, reservationId, limit.
     */
    public static final String FREE_ROOMS_FOR_CHANGE = freeRooms("AND r.id <> ? ", "ro.id IN (SELECT room_id FROM reservation_rooms WHERE reservation_id = ?) DESC, ");

    private static String freeRooms(String exception, String order) {
        return "SELECT ro.id FROM rooms ro "
      + "WHERE ro.hotel_id = ? AND ro.room_type_id = ? AND ro.active = 1 AND ro.cleaning_status <> 'OUT_OF_SERVICE' "
      + "AND NOT EXISTS (SELECT 1 FROM reservation_rooms rr JOIN reservations r ON r.id = rr.reservation_id "
      + "  WHERE rr.room_id = ro.id AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN') "
      + "  AND (r.status <> 'PENDING' OR r.hold_expires_at > ?) "
      + "  AND r.check_in < ? AND r.check_out > ? " + exception + ") "
      + "ORDER BY " + order + "ro.number LIMIT ?";
    }

    /** The nightly price of room type rt on a date: the seasonal rate, or the base price outside every season. Parameter: the date. */
    public static final String PRICE_ON = "COALESCE((SELECT sr.price_minor FROM seasonal_rates sr WHERE sr.room_type_id = rt.id AND ? BETWEEN sr.from_date AND sr.to_date LIMIT 1), rt.base_price_minor)";

    public static final String INSERT_RESERVATION =
        "INSERT INTO reservations (guest_id, hotel_id, check_in, check_out, guest_count, status, hold_expires_at, total_minor, source, "
      + "policy_type, free_cancellation_hours, penalty_percent, promo_code, special_requests, created_at) "
      + "VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    public static final String INSERT_RESERVATION_ROOM = "INSERT INTO reservation_rooms (reservation_id, room_id, nightly_rate_minor) VALUES (?, ?, ?)";

    /** Confirms a reservation only if it is still Pending and its hold has not expired. Parameters: id, now. */
    public static final String CONFIRM_IF_HELD =
        "UPDATE reservations SET status = 'CONFIRMED', hold_expires_at = NULL WHERE id = ? AND status = 'PENDING' AND hold_expires_at > ?";
}
