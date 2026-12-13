package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Default: free cancellation until 72 hours before check-in, then a 50 percent penalty. */
public class ModeratePolicy extends CancellationPolicy {
    public ModeratePolicy() { this(72, BigDecimal.valueOf(50)); }
    public ModeratePolicy(int freeHours, BigDecimal penaltyPercent) { super(freeHours, penaltyPercent); }
    @Override public String type() { return "MODERATE"; }
    @Override public BigDecimal calculateRefund(Reservation reservation, LocalDateTime at) { return refundWithFreeWindow(reservation, at); }
}
