package stayhub.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/**
 * Strategy for refunds (Figure 10.5). A guest who cancels at least {@code freeCancellationHours} before
 * check-in (14:00) gets everything back. Later, the penalty is {@code penaltyPercent} of the total price.
 */
public abstract class CancellationPolicy {
    public static final int CHECK_IN_HOUR = 14;

    private final int freeCancellationHours;
    private final BigDecimal penaltyPercent;

    protected CancellationPolicy(int freeCancellationHours, BigDecimal penaltyPercent) {
        if (freeCancellationHours < 0) throw new IllegalArgumentException("Hours must be 0 or more");
        if (penaltyPercent.signum() < 0 || penaltyPercent.compareTo(BigDecimal.valueOf(100)) > 0) throw new IllegalArgumentException("Percent must be 0 to 100");
        this.freeCancellationHours = freeCancellationHours;
        this.penaltyPercent = penaltyPercent;
    }

    public int getFreeCancellationHours() { return freeCancellationHours; }
    public BigDecimal getPenaltyPercent() { return penaltyPercent; }
    public abstract String type();

    /** Amount returned to the guest when the reservation is cancelled at the given time. */
    public abstract BigDecimal calculateRefund(Reservation reservation, LocalDateTime at);

    /** Penalty that the hotel keeps when the guest cancels after the free period. */
    public BigDecimal penaltyFor(Reservation reservation) {
        return reservation.getTotalPrice().multiply(penaltyPercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    /** Shared rule of the three refundable policies. */
    protected BigDecimal refundWithFreeWindow(Reservation reservation, LocalDateTime at) {
        LocalDateTime deadline = reservation.getCheckIn().atTime(CHECK_IN_HOUR, 0).minusHours(freeCancellationHours);
        if (!at.isAfter(deadline)) return reservation.getTotalPrice();
        return reservation.getTotalPrice().subtract(penaltyFor(reservation));
    }

    /** Creates the policy object for a stored type name. */
    public static CancellationPolicy of(String type, int hours, int percent) {
        BigDecimal p = BigDecimal.valueOf(percent);
        switch (type) {
            case "FLEXIBLE":       return new FlexiblePolicy(hours, p);
            case "MODERATE":       return new ModeratePolicy(hours, p);
            case "STRICT":         return new StrictPolicy(hours, p);
            case "NON_REFUNDABLE": return new NonRefundablePolicy();
            default: throw new IllegalArgumentException("Unknown policy type " + type);
        }
    }
}
