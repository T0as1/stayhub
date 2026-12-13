package stayhub.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import stayhub.model.CleaningStatus;
import stayhub.model.DateRange;
import stayhub.model.IssueStatus;
import stayhub.model.Room;
import stayhub.model.MaintenanceIssue;

/** Stores rooms and their physical status (Figure 10.9). */
public class RoomRepository implements Repository<Room> {
    private static final String COLUMNS = "id, hotel_id, room_type_id, number, floor, cleaning_status, occupied, active";
    private final Database db;

    public RoomRepository(Database db) { this.db = db; }

    private static Room map(ResultSet rs) throws java.sql.SQLException {
        return new Room(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getInt(5), CleaningStatus.valueOf(rs.getString(6)), rs.getInt(7) == 1, rs.getInt(8) == 1);
    }

    @Override public Room findById(long id) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM rooms WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
            }
        });
    }

    /** UC-24: inserts a room, or changes its number, its floor and whether it is in use. The cleaning status is saved only by {@link #update}. */
    @Override public Room save(Room room) {
        return db.inTransaction(c -> {
            boolean isNew = room.getId() == 0;
            try (PreparedStatement ps = c.prepareStatement(isNew ? "INSERT INTO rooms (number, floor, active, hotel_id, room_type_id, cleaning_status) VALUES (?,?,?,?,?,?)" : "UPDATE rooms SET number = ?, floor = ?, active = ? WHERE id = ?")) {
                ps.setString(1, room.getNumber()); ps.setInt(2, room.getFloor()); ps.setInt(3, room.isActive() ? 1 : 0);
                if (isNew) { ps.setLong(4, room.getHotelId()); ps.setLong(5, room.getRoomTypeId()); ps.setString(6, room.getCleaningStatus().name()); } else ps.setLong(4, room.getId());
                ps.executeUpdate();
            }
            if (!isNew) return room;
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT " + COLUMNS + " FROM rooms WHERE id = last_insert_rowid()")) { rs.next(); return map(rs); }
        });
    }

    /** UC-24: takes a room out of use, unless a current or future reservation needs it. */
    public boolean deactivate(long roomId) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET active = 0 WHERE id = ? AND occupied = 0 AND NOT EXISTS (SELECT 1 FROM reservation_rooms rr JOIN reservations r ON r.id = rr.reservation_id "
                    + "WHERE rr.room_id = rooms.id AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN'))")) {
                ps.setLong(1, roomId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** UC-29 and UC-35: the number of rooms in use of a hotel, or of all hotels that are open for booking if the id is 0. */
    public int countActive(long hotelId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM rooms r JOIN hotels h ON h.id = r.hotel_id WHERE r.active = 1 AND (r.hotel_id = ? OR (? = 0 AND h.status = 'ACTIVE'))")) {
                ps.setLong(1, hotelId); ps.setLong(2, hotelId);
                try (ResultSet rs = ps.executeQuery()) { rs.next(); return rs.getInt(1); }
            }
        });
    }

    public List<Room> findByHotel(long hotelId) {
        return db.query(c -> {
            List<Room> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM rooms WHERE hotel_id = ? ORDER BY number")) {
                ps.setLong(1, hotelId);
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
            }
            return out;
        });
    }

    /** UC-18: a clean, empty, active room of the type that no other reservation needs during the stay, or null if none is ready. */
    public Room findCleanRoom(long hotelId, long roomTypeId, DateRange stay, LocalDateTime now) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM rooms WHERE active = 1 AND occupied = 0 AND cleaning_status = 'CLEAN' AND id IN (" + ReservationSql.FREE_ROOMS + ") ORDER BY number LIMIT 1")) {
                ps.setLong(1, hotelId); ps.setLong(2, roomTypeId); ps.setString(3, Sql.ts(now)); ps.setString(4, Sql.d(stay.checkOut())); ps.setString(5, Sql.d(stay.checkIn())); ps.setInt(6, Integer.MAX_VALUE);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
            }
        });
    }

    /** Saves the status of a room without a guest, only if the stored status is still the expected one. */
    public boolean update(Room room, CleaningStatus expected) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET cleaning_status = ? WHERE id = ? AND cleaning_status = ? AND occupied = 0")) {
                ps.setString(1, room.getCleaningStatus().name()); ps.setLong(2, room.getId()); ps.setString(3, expected.name());
                return ps.executeUpdate() == 1;
            }
        });
    }

    /** A clean, empty, active room of the given type, or null if none is ready. */
    public Room findCleanRoom(long hotelId, long roomTypeId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM rooms WHERE hotel_id = ? AND room_type_id = ? AND active = 1 AND occupied = 0 AND cleaning_status = 'CLEAN' ORDER BY number LIMIT 1")) {
                ps.setLong(1, hotelId); ps.setLong(2, roomTypeId);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
            }
        });
    }

    public void updateStatus(long roomId, CleaningStatus status) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET cleaning_status = ? WHERE id = ?")) {
                ps.setString(1, status.name()); ps.setLong(2, roomId); return ps.executeUpdate();
            }
        });
    }

    /** UC-23 and UC-24: inserts or updates a maintenance issue. */
    public MaintenanceIssue saveIssue(MaintenanceIssue issue) {
        return db.inTransaction(c -> {
            if (issue.getId() != 0) {
                try (PreparedStatement ps = c.prepareStatement("UPDATE maintenance_issues SET status = ? WHERE id = ?")) {
                    ps.setString(1, issue.getStatus().name()); ps.setLong(2, issue.getId()); ps.executeUpdate();
                }
                return issue;
            }
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO maintenance_issues (room_id, description, status, reported_by, reported_at) VALUES (?,?,?,?,?)")) {
                ps.setLong(1, issue.getRoomId()); ps.setString(2, issue.getDescription()); ps.setString(3, issue.getStatus().name()); ps.setLong(4, issue.getReportedBy());
                ps.setString(5, Sql.ts(issue.getReportedAt())); ps.executeUpdate();
            }
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                rs.next();
                return new MaintenanceIssue(rs.getLong(1), issue.getRoomId(), issue.getDescription(), issue.getStatus(), issue.getReportedBy(), issue.getReportedAt());
            }
        });
    }

    /** UC-24: one maintenance issue. */
    public MaintenanceIssue findIssue(long issueId) {
        List<MaintenanceIssue> found = findIssues("i.id = ?", issueId);
        return found.isEmpty() ? null : found.get(0);
    }

    /** UC-24: the open maintenance issues of a hotel. */
    public List<MaintenanceIssue> findOpenIssues(long hotelId) { return findIssues("i.status = 'OPEN' AND r.hotel_id = ?", hotelId); }

    private List<MaintenanceIssue> findIssues(String where, long param) {
        return db.query(c -> {
            List<MaintenanceIssue> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT i.id, i.room_id, i.description, i.status, i.reported_by, i.reported_at FROM maintenance_issues i JOIN rooms r ON r.id = i.room_id WHERE " + where + " ORDER BY i.id")) {
                ps.setLong(1, param);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new MaintenanceIssue(rs.getLong(1), rs.getLong(2), rs.getString(3), IssueStatus.valueOf(rs.getString(4)), rs.getLong(5), Sql.ts(rs.getString(6))));
                }
            }
            return out;
        });
    }
}
