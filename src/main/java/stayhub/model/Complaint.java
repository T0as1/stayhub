package stayhub.model;

import java.time.LocalDateTime;

/** A guest's complaint (Figure 10.5). */
public class Complaint {
    private final long id;
    private final long reservationId;
    private final long guestId;
    private long agentId;
    private final String text;
    private ComplaintStatus status;
    private String resolution;
    private final LocalDateTime createdAt;
    public Complaint(long id, long reservationId, long guestId, long agentId, String text, ComplaintStatus status, String resolution, LocalDateTime createdAt) {
        this.id = id;
        this.reservationId = reservationId;
        this.guestId = guestId;
        this.agentId = agentId;
        this.text = text;
        this.status = status;
        this.resolution = resolution;
        this.createdAt = createdAt;
    }

    public long getId() { return id; }
    public long getReservationId() { return reservationId; }
    public long getGuestId() { return guestId; }
    public long getAgentId() { return agentId; }
    public String getText() { return text; }
    public ComplaintStatus getStatus() { return status; }
    public String getResolution() { return resolution; }
    public LocalDateTime getCreatedAt() { return createdAt; }

    private void move(ComplaintStatus to, ComplaintStatus... from) {
        for (ComplaintStatus f : from) if (status == f) { status = to; return; }
        throw new IllegalStateException("A " + status + " complaint cannot become " + to);
    }

    /** Figure 8.5: Submitted -> Assigned. */
    public void assignTo(long agentId) { move(ComplaintStatus.ASSIGNED, ComplaintStatus.SUBMITTED); this.agentId = agentId; }
    /** Assigned -> InReview, when the agent opens the complaint. */
    public void open() { move(ComplaintStatus.IN_REVIEW, ComplaintStatus.ASSIGNED); }
    /** InReview -> RefundProcessing, when the agent issues a refund. */
    public void startRefund() { move(ComplaintStatus.REFUND_PROCESSING, ComplaintStatus.IN_REVIEW); }
    /** RefundProcessing -> InReview, when the gateway fails. */
    public void refundFailed() { move(ComplaintStatus.IN_REVIEW, ComplaintStatus.REFUND_PROCESSING); }
    /** InReview or RefundProcessing -> Resolved, with the reply to the guest. */
    public void resolve(String text) { move(ComplaintStatus.RESOLVED, ComplaintStatus.IN_REVIEW, ComplaintStatus.REFUND_PROCESSING); this.resolution = text; }
    /** Resolved -> Closed. */
    public void close() { move(ComplaintStatus.CLOSED, ComplaintStatus.RESOLVED); }
}
