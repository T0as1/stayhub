package stayhub.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import stayhub.model.*;

/** Stores users of all roles in one table and rebuilds the right subclass from the role column. */
public class UserRepository implements Repository<User> {
    private static final String COLUMNS = "id, name, email, phone, password_hash, role, active, national_id, hotel_id";
    private final Database db;

    public UserRepository(Database db) { this.db = db; }

    private static User map(ResultSet rs) throws SQLException {
        long id = rs.getLong(1); String name = rs.getString(2), email = rs.getString(3), phone = rs.getString(4), hash = rs.getString(5);
        Role role = Role.valueOf(rs.getString(6)); boolean active = rs.getInt(7) == 1; String nid = rs.getString(8); long hotel = rs.getLong(9);
        switch (role) {
            case GUEST:        return new Guest(id, name, email, phone, hash, role, active, nid);
            case RECEPTIONIST: return new Receptionist(id, name, email, phone, hash, role, active, hotel);
            case HOUSEKEEPING: return new HousekeepingStaff(id, name, email, phone, hash, role, active, hotel);
            case MANAGER:      return new HotelManager(id, name, email, phone, hash, role, active, hotel);
            case SUPPORT:      return new SupportAgent(id, name, email, phone, hash, role, active);
            default:           return new Admin(id, name, email, phone, hash, role, active);
        }
    }

    @Override public User findById(long id) { return one("WHERE id = ?", String.valueOf(id)); }
    public User findByEmail(String email) { return one("WHERE email = ? COLLATE NOCASE", email); }

    private User one(String where, String param) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users " + where)) {
                ps.setString(1, param);
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? map(rs) : null; }
            }
        });
    }

    @Override public User save(User user) {
        return db.inTransaction(c -> {
            Long hotelId = user instanceof HotelStaff ? ((HotelStaff) user).getHotelId() : null;
            String nid = user instanceof Guest ? ((Guest) user).getNationalId() : null;
            if (user.getId() == 0) {
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO users (name, email, phone, password_hash, role, active, national_id, hotel_id) VALUES (?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, user.getName()); ps.setString(2, user.getEmail()); ps.setString(3, user.getPhone()); ps.setString(4, user.getPasswordHash()); ps.setString(5, user.getRole().name());
                    ps.setInt(6, user.isActive() ? 1 : 0); ps.setString(7, nid); if (hotelId == null) ps.setNull(8, java.sql.Types.INTEGER); else ps.setLong(8, hotelId);
                    ps.executeUpdate();
                }
                try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) { rs.next(); long id = rs.getLong(1);
                    try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users WHERE id = ?")) { ps.setLong(1, id); try (ResultSet r2 = ps.executeQuery()) { r2.next(); return map(r2); } } }
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET name = ?, phone = ?, password_hash = ?, active = ? WHERE id = ?")) {
                ps.setString(1, user.getName()); ps.setString(2, user.getPhone()); ps.setString(3, user.getPasswordHash()); ps.setInt(4, user.isActive() ? 1 : 0); ps.setLong(5, user.getId());
                ps.executeUpdate();
            }
            return user;
        });
    }

    private List<User> list(String where, String... params) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users " + where + " ORDER BY name")) {
                for (int k = 0; k < params.length; k++) ps.setString(k + 1, params[k]);
                List<User> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(map(rs)); }
                return out;
            }
        });
    }

    /** UC-32: the users whose name, email or role contains the text. An empty text returns every user. */
    public List<User> search(String text) {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        return list("WHERE name LIKE ? OR email LIKE ? OR role LIKE ?", like, like, like);
    }

    /** UC-28: the staff accounts of one hotel. */
    public List<User> findStaff(long hotelId) { return list("WHERE hotel_id = ?", String.valueOf(hotelId)); }

    /** The users with one role, for example the support agents or the admins. */
    public List<User> findByRole(Role role) { return list("WHERE role = ?", role.name()); }

    /** Stores a notification for its user. */
    public Notification saveNotification(Notification notification) {
        return db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO notifications (user_id, type, message, sent_at, delivered) VALUES (?,?,?,?,?)")) {
                ps.setLong(1, notification.getUserId()); ps.setString(2, notification.getType().name()); ps.setString(3, notification.getMessage());
                ps.setString(4, notification.getSentAt() == null ? null : notification.getSentAt().toString()); ps.setInt(5, notification.isDelivered() ? 1 : 0);
                ps.executeUpdate();
            }
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
                rs.next();
                return new Notification(rs.getLong(1), notification.getUserId(), notification.getType(), notification.getMessage(), notification.getSentAt(), notification.isDelivered());
            }
        });
    }

    /** The notifications of a user, newest first. */
    public List<Notification> findNotifications(long userId) {
        return db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT id, user_id, type, message, sent_at, delivered FROM notifications WHERE user_id = ? ORDER BY id DESC")) {
                ps.setLong(1, userId);
                List<Notification> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Notification(rs.getLong(1), rs.getLong(2), NotificationType.valueOf(rs.getString(3)), rs.getString(4),
                            rs.getString(5) == null ? null : LocalDateTime.parse(rs.getString(5)), rs.getInt(6) == 1));
                }
                return out;
            }
        });
    }
}
