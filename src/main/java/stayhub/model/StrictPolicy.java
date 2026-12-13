package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Default: free cancellation until 168 hours before check-in, then a 100 percent penalty. */
public class StrictPolicy extends CancellationPolicy {
    public StrictPolicy() { this(168, BigDecimal.valueOf(100)); }
    public StrictPolicy(int freeHours, BigDecimal penaltyPercent) { super(freeHours, penaltyPercent); }
    @Override public String type() { return "STRICT"; }
    @Override public BigDecimal calculateRefund(Reservation reservation, LocalDateTime at) { return refundWithFreeWindow(reservation, at); }
}
