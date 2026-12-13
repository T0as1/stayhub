package stayhub.gateway;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;
import stayhub.model.PaymentDetails;

/**
 * In-process stand-in for a payment provider. A card ending in 0000 is declined, as is any amount
 * above the limit, which lets the demo and the tests exercise the failure paths.
 */
public class SimulatedPaymentGateway implements PaymentGateway {
    public static final String DECLINED_CARD = "0000";
    private static final BigDecimal LIMIT = new BigDecimal("1000000.00");
    private final AtomicInteger counter = new AtomicInteger();
    private volatile boolean failRefunds;

    @Override public String authorize(BigDecimal amount, PaymentDetails details) {
        if (details == null || DECLINED_CARD.equals(details.cardLast4()) || amount.compareTo(LIMIT) > 0 || amount.signum() <= 0) return null;
        return "SIM-" + counter.incrementAndGet();
    }

    @Override public boolean refund(String reference, BigDecimal amount) { return !failRefunds && reference != null && amount.signum() > 0; }

    /** For tests: makes every refund fail, to exercise the pending-refund path. */
    public void setFailRefunds(boolean fail) { this.failRefunds = fail; }
}
