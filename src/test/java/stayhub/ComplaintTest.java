package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import stayhub.model.Complaint;
import stayhub.model.ComplaintStatus;

/** The complaint life cycle of Figure 8.5. */
class ComplaintTest {
    private Complaint submitted() { return new Complaint(1, 10, 20, 0, "The room was not cleaned.", ComplaintStatus.SUBMITTED, null, LocalDateTime.of(2026, 11, 24, 10, 0)); }

    @Test void aComplaintWithoutRefundGoesFromSubmittedToClosed() {
        Complaint c = submitted();
        c.assignTo(7);
        assertEquals(ComplaintStatus.ASSIGNED, c.getStatus());
        assertEquals(7, c.getAgentId());
        c.open();
        assertEquals(ComplaintStatus.IN_REVIEW, c.getStatus());
        c.resolve("We are sorry. The housekeeping team was informed.");
        assertEquals(ComplaintStatus.RESOLVED, c.getStatus());
        c.close();
        assertEquals(ComplaintStatus.CLOSED, c.getStatus());
    }

    @Test void aFailedRefundReturnsTheComplaintToReview() {
        Complaint c = submitted();
        c.assignTo(7); c.open(); c.startRefund();
        assertEquals(ComplaintStatus.REFUND_PROCESSING, c.getStatus());
        c.refundFailed();
        assertEquals(ComplaintStatus.IN_REVIEW, c.getStatus());
        c.startRefund(); c.resolve("Refunded 500.00.");
        assertEquals(ComplaintStatus.RESOLVED, c.getStatus());
    }

    @Test void stepsCannotBeSkipped() {
        Complaint c = submitted();
        assertThrows(IllegalStateException.class, c::open);                    // not assigned yet
        assertThrows(IllegalStateException.class, () -> c.resolve("reply"));   // not in review yet
        assertThrows(IllegalStateException.class, c::close);                   // not resolved yet
        c.assignTo(7);
        assertThrows(IllegalStateException.class, () -> c.assignTo(8));        // already assigned
    }
}
