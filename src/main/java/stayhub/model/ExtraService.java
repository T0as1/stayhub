package stayhub.model;

import java.math.BigDecimal;

/** An extra sold by a hotel, for example breakfast. */
public class ExtraService {
    private final long id;
    private final long hotelId;
    private String name;
    private BigDecimal price;
    private boolean active;
    public ExtraService(long id, long hotelId, String name, BigDecimal price, boolean active) {
        this.id = id;
        this.hotelId = hotelId;
        this.name = name;
        this.price = price;
        this.active = active;
    }

    public long getId() { return id; }
    public long getHotelId() { return hotelId; }
    public String getName() { return name; }
    public BigDecimal getPrice() { return price; }
    public boolean isActive() { return active; }
    public void setName(String name) { this.name = name; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public void setActive(boolean active) { this.active = active; }
    public BigDecimal priceFor(int quantity) { return price.multiply(BigDecimal.valueOf(quantity)); }

}
