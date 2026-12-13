package stayhub.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.ReservationRepository;
import stayhub.repository.UserRepository;

/** Complaints of guests and their handling by support agents (UC-37 to UC-39). */
public class ComplaintService {
    private final AccessControl access;
    private final ReservationRepository reservations;
    private final UserRepository users;
    private final PaymentService payments;
    private final InvoiceService invoices;
    private final NotificationService notifier;
    private final AuditLog audit;
    private final Clock clock;

    public ComplaintService(AccessControl access, ReservationRepository reservations, UserRepository users, PaymentService payments, InvoiceService invoices, NotificationService notifier, AuditLog audit, Clock clock) {
        this.access = access; this.reservations = reservations; this.users = users; this.payments = payments; this.invoices = invoices; this.notifier = notifier; this.audit = audit; this.clock = clock;
    }

    /** UC-37: records the complaint and assigns it to the agent with the fewest open complaints. */
    public Complaint submitComplaint(Guest guest, long reservationId, String text) {
        access.requireGuest(guest.getId());
        if (!guest.may(Permission.BOOKING)) throw new SecurityException("You are not allowed to report a problem");
        Reservation reservation = reservations.findById(reservationId);
        if (reservation == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        Complaint complaint = guest.submitComplaint(reservation, text, LocalDateTime.now(clock));
        Complaint earlier = reservations.findComplaintOf(reservationId);
        if (earlier != null && earlier.getStatus() != ComplaintStatus.CLOSED) throw new IllegalStateException("This reservation already has an open complaint");
        long agentId = reservations.findLeastBusyAgent();
        if (agentId != 0) complaint.assignTo(agentId);                       // without an active agent the complaint stays Submitted
        complaint = reservations.saveComplaint(complaint);
        audit.record(guest.getId(), "Complaint submitted", "complaint:" + complaint.getId());
        if (agentId != 0) notifier.sendMessage(agentId, "Complaint " + complaint.getId() + " about reservation " + reservationId + " was assigned to you.");
        return complaint;
    }

    /** UC-37: the complaint of a reservation with its status and reply, or null. */
    public Complaint findComplaint(long reservationId) {
        Reservation reservation = reservations.findById(reservationId);
        if (reservation == null) throw new IllegalArgumentException("Unknown reservation " + reservationId);
        access.requireGuest(reservation.getGuestId());
        return reservations.findComplaintOf(reservationId);
    }

    private void requireAgent(long agentId) {
        access.requireSelf(agentId);
        User user = users.findById(agentId);
        if (user == null || !user.may(Permission.COMPLAINT_HANDLING)) throw new SecurityException("Only a support agent may do this");
    }

    private Complaint find(long complaintId) {
        Complaint complaint = reservations.findComplaint(complaintId);
        if (complaint == null) throw new IllegalArgumentException("Unknown complaint " + complaintId);
        return complaint;
    }

    private Complaint findForAgent(long complaintId) {
        Complaint complaint = find(complaintId);
        access.requireAgentOf(complaint);
        return complaint;
    }

    /** The complaint of the agent. An agent never works on the complaint of another agent. */
    private Complaint findOwn(long agentId, long complaintId) {
        requireAgent(agentId);
        Complaint complaint = find(complaintId);
        if (complaint.getAgentId() != agentId) throw new SecurityException("This complaint belongs to another agent");
        return complaint;
    }

    private void update(Complaint complaint, ComplaintStatus expected) {
        if (!reservations.updateComplaint(complaint, expected)) throw new IllegalStateException("The complaint was changed by someone else, please try again");
    }

    private static void requireReply(String text) { if (text == null || text.isBlank() || text.length() > 1000) throw new IllegalArgumentException("The reply needs 1 to 1,000 characters"); }

    /** UC-38: the reservation of a complaint. */
    public Reservation findReservation(Complaint complaint) {
        access.requireAgentOf(complaint);
        return reservations.findById(complaint.getReservationId());
    }

    /** UC-38: the guest who wrote a complaint. */
    public User findGuest(Complaint complaint) {
        access.requireAgentOf(complaint);
        return users.findById(complaint.getGuestId());
    }

    /** UC-39: the amount paid minus the amount already refunded. */
    public BigDecimal findRefundable(long complaintId) { return invoices.amountPaid(findForAgent(complaintId).getReservationId()); }

    /** UC-38: the complaints of an agent that are not Closed. Complaints that found no active agent when they were sent go to the agent who asks first. */
    public List<Complaint> findAssigned(long agentId) {
        requireAgent(agentId);
        for (Complaint waiting : reservations.findComplaints(0)) {
            waiting.assignTo(agentId);
            reservations.updateComplaint(waiting, ComplaintStatus.SUBMITTED);       // false: another agent was faster
        }
        return reservations.findComplaints(agentId);
    }

    /** UC-38: moves an Assigned complaint to InReview. A complaint that was opened before stays as it is. */
    public Complaint openComplaint(long agentId, long complaintId) {
        Complaint complaint = findOwn(agentId, complaintId);
        if (complaint.getStatus() != ComplaintStatus.ASSIGNED) return complaint;
        complaint.open();
        update(complaint, ComplaintStatus.ASSIGNED);
        audit.record(agentId, "Complaint opened", "complaint:" + complaintId);
        return complaint;
    }

    /** UC-38: the payment history of the reservation of the complaint. */
    public List<Payment> findPayments(long complaintId) { return reservations.findPayments(findForAgent(complaintId).getReservationId()); }

    /** UC-38: saves the reply, sets the complaint to Resolved and notifies the guest. */
    public void resolve(long agentId, long complaintId, String reply) {
        Complaint complaint = findOwn(agentId, complaintId);
        requireReply(reply);
        ComplaintStatus before = complaint.getStatus();
        complaint.resolve(reply.trim());
        update(complaint, before);
        audit.record(agentId, "Complaint resolved", "complaint:" + complaintId);
        notifier.sendMessage(complaint.getGuestId(), "Your complaint about reservation " + complaint.getReservationId() + " was answered: " + complaint.getResolution());
    }

    /**
     * UC-39: refunds through the payment service. After an approved refund the complaint is Resolved, and the note is the reply to the guest.
     * After a failed refund the complaint is InReview again, and the returned payment is Declined.
     */
    public Payment issueRefund(long agentId, long complaintId, BigDecimal amount, String note) {
        Complaint complaint = findOwn(agentId, complaintId);
        requireReply(note);
        if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("Enter an amount of more than 0 with at most two decimals");
        complaint.startRefund();
        update(complaint, ComplaintStatus.IN_REVIEW);                        // from here on no second refund can start
        Payment refund = null;
        try {
            BigDecimal refundable = invoices.amountPaid(complaint.getReservationId());
            if (amount.compareTo(refundable) > 0) throw new IllegalArgumentException("At most " + refundable + " can be refunded");
            refund = payments.refund(complaint.getReservationId(), amount);
        } finally {
            if (refund == null || refund.getStatus() != PaymentStatus.APPROVED) { complaint.refundFailed(); update(complaint, ComplaintStatus.REFUND_PROCESSING); }
        }
        if (refund.getStatus() != PaymentStatus.APPROVED) {
            audit.record(agentId, "Refund of " + refund.getAmount() + " failed", "complaint:" + complaintId);
            return refund;
        }
        invoices.recordRefund(complaint.getReservationId(), "for complaint " + complaintId, amount);
        audit.record(agentId, "Refund of " + refund.getAmount() + " issued", "complaint:" + complaintId);
        resolve(agentId, complaintId, note);
        return refund;
    }

    /** UC-38: closes a Resolved complaint when the guest acknowledges the reply or the agent closes it. */
    public void close(long userId, long complaintId) {
        access.requireSelf(userId);
        Complaint complaint = find(complaintId);
        if (complaint.getGuestId() != userId) findOwn(userId, complaintId);
        complaint.close();
        update(complaint, ComplaintStatus.RESOLVED);
        audit.record(userId, "Complaint closed", "complaint:" + complaintId);
    }
}
