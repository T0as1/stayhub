package stayhub.model;

import java.time.LocalDateTime;

/** One line of the audit log. */
public class AuditLogEntry {
    private final long id;
    private final long userId;
    private final String action;
    private final String entityRef;
    private final LocalDateTime at;
    public AuditLogEntry(long id, long userId, String action, String entityRef, LocalDateTime at) {
        this.id = id;
        this.userId = userId;
        this.action = action;
        this.entityRef = entityRef;
        this.at = at;
    }

    public long getId() { return id; }
    public long getUserId() { return userId; }
    public String getAction() { return action; }
    public String getEntityRef() { return entityRef; }
    public LocalDateTime getAt() { return at; }
    public String describe() { return at + " user " + userId + ": " + action + (entityRef == null ? "" : " (" + entityRef + ")"); }

}
