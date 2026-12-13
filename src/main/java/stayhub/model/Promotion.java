package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A discount code of a hotel. */
public class Promotion {
    private final long id;
    private final long hotelId;
    private final String code;
    private int discountPercent;
    private LocalDate validFrom;
    private LocalDate validTo;
    private boolean active;
    public Promotion(long id, long hotelId, String code, int discountPercent, LocalDate validFrom, LocalDate validTo, boolean active) {
        this.id = id;
        this.hotelId = hotelId;
        this.code = code;
        this.discountPercent = discountPercent;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.active = active;
    }

    public long getId() { return id; }
    public long getHotelId() { return hotelId; }
    public String getCode() { return code; }
    public int getDiscountPercent() { return discountPercent; }
    public LocalDate getValidFrom() { return validFrom; }
    public LocalDate getValidTo() { return validTo; }
    public boolean isActive() { return active; }
    public void setDiscountPercent(int discountPercent) { this.discountPercent = discountPercent; }
    public void setValidFrom(LocalDate validFrom) { this.validFrom = validFrom; }
    public void setValidTo(LocalDate validTo) { this.validTo = validTo; }
    public void setActive(boolean active) { this.active = active; }

    public boolean isValid(LocalDate on) { return active && !on.isBefore(validFrom) && !on.isAfter(validTo); }

    public BigDecimal discountFor(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(discountPercent)).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
    }

}
