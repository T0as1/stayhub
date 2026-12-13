package stayhub.model;

import java.math.BigDecimal;

/** One line of an invoice. */
public class InvoiceLine {
    private final String description;
    private final BigDecimal amount;
    public InvoiceLine(String description, BigDecimal amount) {
        this.description = description;
        this.amount = amount;
    }

    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    /** A refund to the guest (UC-11 and UC-39). It lowers the total, but not the tax. */
    public boolean isRefund() { return amount.signum() < 0 && description.startsWith("Refund "); }
}
