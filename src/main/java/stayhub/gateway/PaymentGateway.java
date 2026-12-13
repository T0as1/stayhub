package stayhub.gateway;

import java.math.BigDecimal;
import stayhub.model.PaymentDetails;

/** Interface of the external payment provider (CON-11). A real provider can replace the simulation. */
public interface PaymentGateway {
    /** Authorizes the amount. Returns the provider's reference, or null if the payment is declined. */
    String authorize(BigDecimal amount, PaymentDetails details);

    /** Refunds part or all of an authorized payment. Returns true if the provider accepted the refund. */
    boolean refund(String reference, BigDecimal amount);
}
