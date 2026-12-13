package stayhub.model;

import java.math.BigDecimal;
import java.util.List;

/** The itemized bill of a reservation (Figure 10.4). */
public class Invoice {
    private long id;
    private final long reservationId;
    private final List<InvoiceLine> lines;
    private BigDecimal taxAmount;
    private BigDecimal total;
    private boolean finalized;
    public Invoice(long id, long reservationId, List<InvoiceLine> lines, BigDecimal taxAmount, BigDecimal total, boolean finalized) {
        this.id = id;
        this.reservationId = reservationId;
        this.lines = lines;
        this.taxAmount = taxAmount;
        this.total = total;
        this.finalized = finalized;
    }

    public long getId() { return id; }
    public long getReservationId() { return reservationId; }
    public List<InvoiceLine> getLines() { return lines; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getTotal() { return total; }
    public boolean isFinalized() { return finalized; }
    public void setId(long id) { this.id = id; }
    public void setTaxAmount(BigDecimal taxAmount) { this.taxAmount = taxAmount; }
    public void setTotal(BigDecimal total) { this.total = total; }
    public void setFinalized(boolean finalized) { this.finalized = finalized; }

    public void addLine(String description, BigDecimal amount) {
        if (finalized) throw new IllegalStateException("Invoice is finalized");
        lines.add(new InvoiceLine(description, amount));
    }

    /** Total = sum of lines + tax at the platform rate. Lines may be negative (discounts, refunds). A refund is subtracted after the tax. */
    public BigDecimal computeTotal(PlatformSettings rates) {
        BigDecimal sum = sumOf(false);
        this.taxAmount = sum.multiply(rates.getTaxRate()).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        this.total = sum.add(taxAmount).add(sumOf(true));
        return total;
    }

    /** The sum of the refund lines, or of all other lines. */
    public BigDecimal sumOf(boolean refunds) {
        return lines.stream().filter(line -> line.isRefund() == refunds).map(InvoiceLine::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void finalizeInvoice() { this.finalized = true; }

}
