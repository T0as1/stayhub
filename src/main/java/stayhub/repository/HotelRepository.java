package stayhub.repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import stayhub.model.*;
import stayhub.util.Money;

/** Stores hotels, room types, promotions and the platform settings (Figure 10.9). */
public class HotelRepository implements Repository<Hotel> {
    private static final String COLUMNS = "id, name, city, address, star_rating, description, status, policy_type, free_cancellation_hours, penalty_percent";
    private final Database db;

    public HotelRepository(Database db) { this.db = db; }

    private static Hotel map(ResultSet rs) throws SQLException {
        return new Hotel(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6), HotelStatus.valueOf(rs.getString(7)),
                CancellationPolicy.of(rs.getString(8), rs.getInt(9), rs.getInt(10)));
    }

    @Override public Hotel findById(long id) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM hotels WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
            }
        });
    }

    /** Inserts a new hotel, or updates the cancellation policy of an existing one. The status of an existing hotel is saved only by {@link #update}. */
    @Override public Hotel save(Hotel hotel) {
        return db.inTransaction(c -> {
            boolean isNew = hotel.getId() == 0;
            try (PreparedStatement ps = c.prepareStatement(isNew ? "INSERT INTO hotels (policy_type, free_cancellation_hours, penalty_percent, name, city, address, star_rating, description, status) VALUES (?,?,?,?,?,?,?,?,?)"
                    : "UPDATE hotels SET policy_type = ?, free_cancellation_hours = ?, penalty_percent = ? WHERE id = ?")) {
                ps.setString(1, hotel.getPolicy().type()); ps.setInt(2, hotel.getPolicy().getFreeCancellationHours()); ps.setInt(3, hotel.getPolicy().getPenaltyPercent().intValue());
                if (isNew) {
                    ps.setString(4, hotel.getName()); ps.setString(5, hotel.getCity()); ps.setString(6, hotel.getAddress()); ps.setInt(7, hotel.getStarRating());
                    ps.setString(8, hotel.getDescription()); ps.setString(9, hotel.getStatus().name());
                } else ps.setLong(4, hotel.getId());
                ps.executeUpdate();
            }
            return isNew ? new Hotel(newId(c), hotel.getName(), hotel.getCity(), hotel.getAddress(), hotel.getStarRating(), hotel.getDescription(), hotel.getStatus(), hotel.getPolicy()) : hotel;
        });
    }

    /** UC-31: saves the status only if the stored status is still the expected one. A hotel with a current or future reservation is not closed. */
    public boolean update(Hotel hotel, HotelStatus expected) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE hotels SET status = ? WHERE id = ? AND status = ? AND (? <> 'CLOSED' OR NOT EXISTS "
                    + "(SELECT 1 FROM reservations r WHERE r.hotel_id = hotels.id AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN')))")) {
                ps.setString(1, hotel.getStatus().name()); ps.setLong(2, hotel.getId()); ps.setString(3, expected.name()); ps.setString(4, hotel.getStatus().name());
                return ps.executeUpdate() == 1;
            }
        });
    }

    /**
     * Active hotels of the city whose free rooms for the whole stay can hold the guests (UC-05).
     * A price range counts only the rooms in that range, and a hotel needs every amenity of the criteria.
     * Availability uses the same overlap rule as the booking transaction.
     */
    public List<Hotel> findAvailable(SearchCriteria criteria, LocalDateTime now) {
        String sql = "SELECT " + COLUMNS.replace("id,", "h.id,").replace(" name,", " h.name,").replace(" city,", " h.city,").replace(" address,", " h.address,")
                + " FROM hotels h WHERE h.city = ? COLLATE NOCASE AND h.status = 'ACTIVE' AND h.star_rating >= ? "
                + "AND (SELECT COALESCE(SUM(rt.capacity), 0) FROM rooms ro JOIN room_types rt ON rt.id = ro.room_type_id "
                + "     WHERE ro.hotel_id = h.id AND ro.active = 1 AND ro.cleaning_status <> 'OUT_OF_SERVICE' AND " + ReservationSql.PRICE_ON + " BETWEEN ? AND ? "
                + "     AND NOT EXISTS (SELECT 1 FROM reservation_rooms rr JOIN reservations r ON r.id = rr.reservation_id "
                + "        WHERE rr.room_id = ro.id AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN') AND (r.status <> 'PENDING' OR r.hold_expires_at > ?) "
                + "        AND r.check_in < ? AND r.check_out > ?)) >= ?"
                + (criteria.amenityIds().isEmpty() ? "" : " AND (SELECT COUNT(*) FROM hotel_amenities ha WHERE ha.hotel_id = h.id AND ha.amenity_id IN ("
                        + String.join(",", Collections.nCopies(criteria.amenityIds().size(), "?")) + ")) = " + criteria.amenityIds().size());
        List<Hotel> hotels = db.query(c -> {
            List<Hotel> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, criteria.city().trim()); ps.setInt(2, criteria.minStars());
                ps.setString(3, Sql.d(criteria.range().checkIn()));
                ps.setLong(4, criteria.minPrice() == null ? 0 : Money.toMinor(criteria.minPrice())); ps.setLong(5, criteria.maxPrice() == null ? Long.MAX_VALUE : Money.toMinor(criteria.maxPrice()));
                ps.setString(6, Sql.ts(now)); ps.setString(7, Sql.d(criteria.range().checkOut())); ps.setString(8, Sql.d(criteria.range().checkIn())); ps.setInt(9, criteria.guestCount());
                for (int k = 0; k < criteria.amenityIds().size(); k++) ps.setLong(10 + k, criteria.amenityIds().get(k));
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
            }
            return out;
        });
        if ("rating".equalsIgnoreCase(criteria.sortBy())) hotels.sort(Comparator.comparingInt(Hotel::getStarRating).reversed());
        else if ("price".equalsIgnoreCase(criteria.sortBy())) hotels.sort(Comparator.comparing(h -> findRoomTypes(h.getId(), criteria.range().checkIn()).get(0).getBasePrice()));   // a found hotel has a room type
        return hotels;
    }

    public BigDecimal lowestPrice(long hotelId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT MIN(base_price_minor) FROM room_types WHERE hotel_id = ?")) {
                ps.setLong(1, hotelId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? Money.fromMinor(rs.getLong(1)) : BigDecimal.ZERO; }
            }
        });
    }

    /** The room types of a hotel with the price that counts for a check-in on the date as their base price, cheapest first. */
    public List<RoomType> findRoomTypes(long hotelId, LocalDate on) {
        return db.query(c -> {
            List<RoomType> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT rt.id, rt.hotel_id, rt.name, rt.capacity, " + ReservationSql.PRICE_ON + " AS price FROM room_types rt WHERE rt.hotel_id = ? ORDER BY price")) {
                ps.setString(1, Sql.d(on)); ps.setLong(2, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(new RoomType(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), Money.fromMinor(rs.getLong(5)))); }
            }
            return out;
        });
    }

    /** The room types of a hotel with their stored base price. */
    public List<RoomType> findRoomTypes(long hotelId) {
        return db.query(c -> {
            List<RoomType> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, hotel_id, name, capacity, base_price_minor FROM room_types WHERE hotel_id = ? ORDER BY base_price_minor")) {
                ps.setLong(1, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(new RoomType(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), Money.fromMinor(rs.getLong(5)))); }
            }
            return out;
        });
    }

    /** The hotel of a room type, or 0 if the type does not exist. */
    public long findHotelIdOf(long roomTypeId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT hotel_id FROM room_types WHERE id = ?")) {
                ps.setLong(1, roomTypeId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : 0L; }
            }
        });
    }

    /** UC-10: the room type of a room. */
    public RoomType findRoomTypeOf(long roomId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT rt.id, rt.hotel_id, rt.name, rt.capacity, rt.base_price_minor FROM room_types rt JOIN rooms ro ON ro.room_type_id = rt.id WHERE ro.id = ?")) {
                ps.setLong(1, roomId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? new RoomType(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), Money.fromMinor(rs.getLong(5))) : null; }
            }
        });
    }

    /** UC-06: how many rooms of a type are free now for the stay. Information only: the hold decides in its own transaction. */
    public int countFreeRooms(RoomType type, DateRange range, LocalDateTime now) {
        return db.query(c -> {
            int count = 0;
            try (PreparedStatement ps = c.prepareStatement(ReservationSql.FREE_ROOMS)) {
                ps.setLong(1, type.getHotelId()); ps.setLong(2, type.getId()); ps.setString(3, Sql.ts(now));
                ps.setString(4, Sql.d(range.checkOut())); ps.setString(5, Sql.d(range.checkIn())); ps.setInt(6, Integer.MAX_VALUE);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) count++; }
            }
            return count;
        });
    }

    /** UC-05 and UC-06: the amenities of a hotel, or every amenity of the platform if the id is 0. */
    public List<Amenity> findAmenities(long hotelId) {
        return db.query(c -> {
            List<Amenity> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, name FROM amenities WHERE ? = 0 OR id IN (SELECT amenity_id FROM hotel_amenities WHERE hotel_id = ?) ORDER BY name")) {
                ps.setLong(1, hotelId); ps.setLong(2, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(new Amenity(rs.getLong(1), rs.getString(2))); }
            }
            return out;
        });
    }

    /** The promotion with this code if it exists for the hotel and is valid on the given day, otherwise null. */
    public Promotion findPromotion(long hotelId, String code, LocalDate on) {
        if (code == null || code.isBlank()) return null;
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT id, hotel_id, code, discount_percent, valid_from, valid_to, active FROM promotions WHERE hotel_id = ? AND code = ? COLLATE NOCASE")) {
                ps.setLong(1, hotelId); ps.setString(2, code.trim());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;
                    Promotion p = new Promotion(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), Sql.d(rs.getString(5)), Sql.d(rs.getString(6)), rs.getInt(7) == 1);
                    return p.isValid(on) ? p : null;
                }
            }
        });
    }

    public PlatformSettings loadSettings() {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT tax_rate, commission_rate FROM platform_settings WHERE id = 1"); ResultSet rs = ps.executeQuery()) {
                rs.next(); return new PlatformSettings(new BigDecimal(rs.getString(1)), new BigDecimal(rs.getString(2)));
            }
        });
    }

    /** UC-31: the hotels with the given status, or all hotels if the status is null. The Pending hotels come first. */
    public List<Hotel> findByStatus(HotelStatus status) {
        return db.query(c -> {
            List<Hotel> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM hotels WHERE ? IS NULL OR status = ? ORDER BY status <> 'PENDING', name")) {
                ps.setString(1, status == null ? null : status.name()); ps.setString(2, status == null ? null : status.name());
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
            }
            return out;
        });
    }

    /** UC-24: inserts or updates a room type. */
    public RoomType saveRoomType(RoomType type) {
        return db.inTransaction(c -> {
            boolean isNew = type.getId() == 0;
            try (PreparedStatement ps = c.prepareStatement(isNew ? "INSERT INTO room_types (name, capacity, base_price_minor, hotel_id) VALUES (?,?,?,?)" : "UPDATE room_types SET name = ?, capacity = ?, base_price_minor = ? WHERE id = ?")) {
                ps.setString(1, type.getName()); ps.setInt(2, type.getCapacity()); ps.setLong(3, Money.toMinor(type.getBasePrice())); ps.setLong(4, isNew ? type.getHotelId() : type.getId());
                ps.executeUpdate();
            }
            return isNew ? new RoomType(newId(c), type.getHotelId(), type.getName(), type.getCapacity(), type.getBasePrice()) : type;
        });
    }

    /** The id of the row that was just inserted. */
    private static long newId(java.sql.Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) { rs.next(); return rs.getLong(1); }
    }

    /** UC-24: stores the price of a room type for a season. The same season again gets the new price, and any other overlap is refused. */
    public void saveSeasonalRate(long roomTypeId, DateRange season, BigDecimal price) {
        String first = Sql.d(season.checkIn()), last = Sql.d(season.checkOut().minusDays(1));       // the table stores the last night
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE seasonal_rates SET price_minor = ? WHERE room_type_id = ? AND from_date = ? AND to_date = ?")) {
                ps.setLong(1, Money.toMinor(price)); ps.setLong(2, roomTypeId); ps.setString(3, first); ps.setString(4, last);
                if (ps.executeUpdate() == 1) return null;
            }
            try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM seasonal_rates WHERE room_type_id = ? AND from_date <= ? AND to_date >= ?")) {
                ps.setLong(1, roomTypeId); ps.setString(2, last); ps.setString(3, first);
                try (ResultSet rs = ps.executeQuery()) { if (rs.next()) throw new IllegalArgumentException("The season overlaps another season of this room type"); }
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO seasonal_rates (room_type_id, from_date, to_date, price_minor) VALUES (?,?,?,?)")) {
                ps.setLong(1, roomTypeId); ps.setString(2, first); ps.setString(3, last); ps.setLong(4, Money.toMinor(price));
                ps.executeUpdate();
            }
            return null;
        });
    }

    /** UC-24: the seasons of a room type with their prices, in the order of their dates. */
    public Map<DateRange, BigDecimal> findSeasonalRates(long roomTypeId) {
        return db.query(c -> {
            Map<DateRange, BigDecimal> out = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT from_date, to_date, price_minor FROM seasonal_rates WHERE room_type_id = ? ORDER BY from_date")) {
                ps.setLong(1, roomTypeId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.put(new DateRange(Sql.d(rs.getString(1)), Sql.d(rs.getString(2)).plusDays(1)), Money.fromMinor(rs.getLong(3))); }
            }
            return out;
        });
    }

    /** UC-20 and UC-25: the extra services of a hotel. */
    public List<ExtraService> findServices(long hotelId) {
        return db.query(c -> {
            List<ExtraService> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, hotel_id, name, price_minor, active FROM extra_services WHERE hotel_id = ? ORDER BY name")) {
                ps.setLong(1, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(new ExtraService(rs.getLong(1), rs.getLong(2), rs.getString(3), Money.fromMinor(rs.getLong(4)), rs.getInt(5) == 1)); }
            }
            return out;
        });
    }

    /** UC-25: inserts or updates an extra service. */
    public ExtraService saveService(ExtraService service) {
        return db.inTransaction(c -> {
            boolean isNew = service.getId() == 0;
            try (PreparedStatement ps = c.prepareStatement(isNew ? "INSERT INTO extra_services (name, price_minor, active, hotel_id) VALUES (?,?,?,?)" : "UPDATE extra_services SET name = ?, price_minor = ?, active = ? WHERE id = ?")) {
                ps.setString(1, service.getName()); ps.setLong(2, Money.toMinor(service.getPrice())); ps.setInt(3, service.isActive() ? 1 : 0); ps.setLong(4, isNew ? service.getHotelId() : service.getId());
                ps.executeUpdate();
            }
            return isNew ? new ExtraService(newId(c), service.getHotelId(), service.getName(), service.getPrice(), service.isActive()) : service;
        });
    }

    /** UC-26: inserts or updates a promotion. */
    public Promotion savePromotion(Promotion promotion) {
        return db.inTransaction(c -> {
            boolean isNew = promotion.getId() == 0;
            try (PreparedStatement ps = c.prepareStatement(isNew ? "INSERT INTO promotions (discount_percent, valid_from, valid_to, active, hotel_id, code) VALUES (?,?,?,?,?,?)"
                    : "UPDATE promotions SET discount_percent = ?, valid_from = ?, valid_to = ?, active = ? WHERE id = ?")) {
                ps.setInt(1, promotion.getDiscountPercent()); ps.setString(2, Sql.d(promotion.getValidFrom())); ps.setString(3, Sql.d(promotion.getValidTo())); ps.setInt(4, promotion.isActive() ? 1 : 0);
                if (isNew) { ps.setLong(5, promotion.getHotelId()); ps.setString(6, promotion.getCode()); } else ps.setLong(5, promotion.getId());
                ps.executeUpdate();
            }
            return isNew ? new Promotion(newId(c), promotion.getHotelId(), promotion.getCode(), promotion.getDiscountPercent(), promotion.getValidFrom(), promotion.getValidTo(), promotion.isActive()) : promotion;
        });
    }

    /** UC-26: every promotion of a hotel, newest first. */
    public List<Promotion> findPromotions(long hotelId) {
        return db.query(c -> {
            List<Promotion> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, hotel_id, code, discount_percent, valid_from, valid_to, active FROM promotions WHERE hotel_id = ? ORDER BY id DESC")) {
                ps.setLong(1, hotelId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Promotion(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), Sql.d(rs.getString(5)), Sql.d(rs.getString(6)), rs.getInt(7) == 1));
                }
            }
            return out;
        });
    }

    /** UC-13, UC-30 and UC-33: inserts or updates a review. */
    public Review saveReview(Review review) {
        return db.inTransaction(c -> {
            if (review.getId() != 0) {
                try (PreparedStatement ps = c.prepareStatement("UPDATE reviews SET hidden = ?, manager_reply = ? WHERE id = ?")) {
                    ps.setInt(1, review.isHidden() ? 1 : 0); ps.setString(2, review.getManagerReply()); ps.setLong(3, review.getId());
                    ps.executeUpdate();
                }
                return review;
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO reviews (reservation_id, hotel_id, guest_id, rating, comment, hidden, manager_reply) VALUES (?,?,?,?,?,?,?)")) {
                ps.setLong(1, review.getReservationId()); ps.setLong(2, review.getHotelId()); ps.setLong(3, review.getGuestId()); ps.setInt(4, review.getRating());
                ps.setString(5, review.getComment()); ps.setInt(6, review.isHidden() ? 1 : 0); ps.setString(7, review.getManagerReply());
                ps.executeUpdate();
            }
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT " + REVIEW_COLUMNS + " FROM reviews WHERE id = last_insert_rowid()")) { rs.next(); return mapReview(rs); }
        });
    }

    private static final String REVIEW_COLUMNS = "id, reservation_id, hotel_id, guest_id, rating, comment, hidden, manager_reply";

    private static Review mapReview(ResultSet rs) throws SQLException {
        return new Review(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getInt(5), rs.getString(6), rs.getInt(7) == 1, rs.getString(8));
    }

    /** UC-30 and UC-33: one review. */
    public Review findReview(long reviewId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + REVIEW_COLUMNS + " FROM reviews WHERE id = ?")) {
                ps.setLong(1, reviewId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? mapReview(rs) : null; }
            }
        });
    }

    /** UC-06, UC-30 and UC-33: the reviews of a hotel, or of all hotels if the id is 0, newest first. */
    public List<Review> findReviews(long hotelId) {
        return db.query(c -> {
            List<Review> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT " + REVIEW_COLUMNS + " FROM reviews WHERE ? = 0 OR hotel_id = ? ORDER BY id DESC")) {
                ps.setLong(1, hotelId); ps.setLong(2, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(mapReview(rs)); }
            }
            return out;
        });
    }

    /** UC-34: stores the tax and commission rates. */
    public void saveSettings(PlatformSettings settings) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE platform_settings SET tax_rate = ?, commission_rate = ? WHERE id = 1")) {
                ps.setString(1, settings.getTaxRate().toPlainString()); ps.setString(2, settings.getCommissionRate().toPlainString());
                return ps.executeUpdate();
            }
        });
    }
}
