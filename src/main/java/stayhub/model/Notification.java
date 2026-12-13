package stayhub.model;

import java.time.LocalDateTime;

/** A message for a user. */
public class Notification {
    private final long id;
    private final long userId;
    private final NotificationType type;
    private final String message;
    private LocalDateTime sentAt;
    private boolean delivered;
    public Notification(long id, long userId, NotificationType type, String message, LocalDateTime sentAt, boolean delivered) {
        this.id = id;
        this.userId = userId;
        this.type = type;
        this.message = message;
        this.sentAt = sentAt;
        this.delivered = delivered;
    }

    public long getId() { return id; }
    public long getUserId() { return userId; }
    public NotificationType getType() { return type; }
    public String getMessage() { return message; }
    public LocalDateTime getSentAt() { return sentAt; }
    public boolean isDelivered() { return delivered; }
    public void setSentAt(LocalDateTime sentAt) { this.sentAt = sentAt; }
    public void setDelivered(boolean delivered) { this.delivered = delivered; }
    public void markSent() { this.sentAt = LocalDateTime.now(); this.delivered = true; }

}
