package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Nothing is ever refunded: the penalty is always 100 percent. */
public class NonRefundablePolicy extends CancellationPolicy {
    public NonRefundablePolicy() { super(0, BigDecimal.valueOf(100)); }
    @Override public String type() { return "NON_REFUNDABLE"; }
    @Override public BigDecimal calculateRefund(Reservation reservation, LocalDateTime at) { return BigDecimal.ZERO.setScale(2); }
}
