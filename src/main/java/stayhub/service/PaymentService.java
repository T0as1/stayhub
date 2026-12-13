package stayhub.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import stayhub.gateway.PaymentGateway;
import stayhub.model.*;
import stayhub.repository.ReservationRepository;

/** Charges and refunds through the payment gateway and records every attempt. It is the only user of the gateway. */
public class PaymentService {
    private final PaymentGateway gateway;
    private final ReservationRepository reservations;
    private final Clock clock;

    public PaymentService(PaymentGateway gateway, ReservationRepository reservations, Clock clock) {
        this.gateway = gateway; this.reservations = reservations; this.clock = clock;
    }

    /** Asks the gateway to authorize the amount and returns the (not yet stored) payment, Approved or Declined. */
    public Payment charge(long reservationId, BigDecimal amount, PaymentDetails details) {
        String ref = amount.signum() == 0 ? "NO-CHARGE" : gateway.authorize(amount, details);     // a promotion of 100 percent leaves nothing to pay
        Payment p = new Payment(0, reservationId, amount, details.method(), PaymentType.CHARGE, PaymentStatus.PENDING, LocalDateTime.now(clock), null);
        if (ref == null) p.markDeclined(); else p.markApproved(ref);
        return p;
    }

    /** Stores a payment that is not part of a booking transaction, for example a declined attempt. */
    public Payment record(Payment payment) { return reservations.savePayment(payment); }

    /**
     * Refunds money of the approved charge of a reservation and stores the refund. If the gateway fails, a
     * Declined refund is stored, so a support agent can see the pending refund.
     */
    public Payment refund(long reservationId, BigDecimal amount) {
        Payment charge = reservations.findPayments(reservationId).stream()
                .filter(p -> p.getType() == PaymentType.CHARGE && p.getStatus() == PaymentStatus.APPROVED && p.getAmount().signum() > 0).findFirst()
                .orElseThrow(() -> new IllegalStateException("Reservation " + reservationId + " has no approved payment to refund"));
        Payment refund = new Payment(0, reservationId, amount, charge.getMethod(), PaymentType.REFUND, PaymentStatus.PENDING, LocalDateTime.now(clock), null);
        if (gateway.refund(charge.getGatewayRef(), amount)) refund.markApproved(charge.getGatewayRef()); else refund.markDeclined();
        return reservations.savePayment(refund);
    }
}
