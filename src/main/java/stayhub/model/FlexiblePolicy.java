package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Default: free cancellation until 24 hours before check-in, then a 10 percent penalty. */
public class FlexiblePolicy extends CancellationPolicy {
    public FlexiblePolicy() { this(24, BigDecimal.valueOf(10)); }
    public FlexiblePolicy(int freeHours, BigDecimal penaltyPercent) { super(freeHours, penaltyPercent); }
    @Override public String type() { return "FLEXIBLE"; }
    @Override public BigDecimal calculateRefund(Reservation reservation, LocalDateTime at) { return refundWithFreeWindow(reservation, at); }
}
