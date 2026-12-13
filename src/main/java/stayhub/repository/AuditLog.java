package stayhub.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import stayhub.model.AuditLogEntry;

/** Append-only record of important changes (CON-8). Nothing can be edited or deleted. */
public class AuditLog {
    private final Database db;

    public AuditLog(Database db) { this.db = db; }

    public void record(long userId, String action, String entityRef) {
        db.inTransaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("INSERT INTO audit_log (user_id, action, entity_ref, at) VALUES (?,?,?,?)")) {
                ps.setLong(1, userId); ps.setString(2, action); ps.setString(3, entityRef); ps.setString(4, Sql.ts(LocalDateTime.now()));
                return ps.executeUpdate();
            }
        });
    }

    /** UC-36: the entries whose user, action or entity contains the text, newest first. Both days are included, and null leaves a side of the period open. */
    public List<AuditLogEntry> find(String text, LocalDate from, LocalDate to) {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        return db.query(c -> {
            List<AuditLogEntry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT a.id, a.user_id, a.action, a.entity_ref, a.at FROM audit_log a LEFT JOIN users u ON u.id = a.user_id "
                    + "WHERE (a.action LIKE ? OR a.entity_ref LIKE ? OR u.name LIKE ? OR u.email LIKE ?) AND a.at >= ? AND a.at < ? ORDER BY a.id DESC")) {
                for (int k = 1; k <= 4; k++) ps.setString(k, like);
                ps.setString(5, from == null ? "" : Sql.d(from)); ps.setString(6, to == null ? "9999" : Sql.d(to.plusDays(1)));
                try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(new AuditLogEntry(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), Sql.ts(rs.getString(5)))); }
            }
            return out;
        });
    }

    public List<AuditLogEntry> findAll() {
        return db.query(c -> {
            List<AuditLogEntry> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, user_id, action, entity_ref, at FROM audit_log ORDER BY id DESC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new AuditLogEntry(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), Sql.ts(rs.getString(5))));
            }
            return out;
        });
    }
}
