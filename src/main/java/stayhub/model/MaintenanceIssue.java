package stayhub.model;

import java.time.LocalDateTime;

/** A defect that makes a room unusable. */
public class MaintenanceIssue {
    private final long id;
    private final long roomId;
    private final String description;
    private IssueStatus status;
    private final long reportedBy;
    private final LocalDateTime reportedAt;
    public MaintenanceIssue(long id, long roomId, String description, IssueStatus status, long reportedBy, LocalDateTime reportedAt) {
        this.id = id;
        this.roomId = roomId;
        this.description = description;
        this.status = status;
        this.reportedBy = reportedBy;
        this.reportedAt = reportedAt;
    }

    public long getId() { return id; }
    public long getRoomId() { return roomId; }
    public String getDescription() { return description; }
    public IssueStatus getStatus() { return status; }
    public long getReportedBy() { return reportedBy; }
    public LocalDateTime getReportedAt() { return reportedAt; }
    public void open() { this.status = IssueStatus.OPEN; }
    public void close() { this.status = IssueStatus.CLOSED; }

}
