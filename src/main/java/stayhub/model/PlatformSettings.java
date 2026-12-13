package stayhub.model;

import java.math.BigDecimal;

/** Tax and commission rates in percent. */
public class PlatformSettings {
    private BigDecimal taxRate;
    private BigDecimal commissionRate;
    public PlatformSettings(BigDecimal taxRate, BigDecimal commissionRate) {
        this.taxRate = taxRate;
        this.commissionRate = commissionRate;
    }

    public BigDecimal getTaxRate() { return taxRate; }
    public BigDecimal getCommissionRate() { return commissionRate; }
    public void setTaxRate(BigDecimal taxRate) { this.taxRate = taxRate; }
    public void setCommissionRate(BigDecimal commissionRate) { this.commissionRate = commissionRate; }
    public void setRates(BigDecimal tax, BigDecimal commission) { this.taxRate = tax; this.commissionRate = commission; }

}
