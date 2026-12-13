package stayhub.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A category of rooms of one hotel (Figure 10.3). */
public class RoomType {
    private final long id;
    private final long hotelId;
    private String name;
    private int capacity;
    private BigDecimal basePrice;
    public RoomType(long id, long hotelId, String name, int capacity, BigDecimal basePrice) {
        this.id = id;
        this.hotelId = hotelId;
        this.name = name;
        this.capacity = capacity;
        this.basePrice = basePrice;
    }

    public long getId() { return id; }
    public long getHotelId() { return hotelId; }
    public String getName() { return name; }
    public int getCapacity() { return capacity; }
    public BigDecimal getBasePrice() { return basePrice; }
    public void setName(String name) { this.name = name; }
    public void setCapacity(int capacity) { this.capacity = capacity; }
    public void setBasePrice(BigDecimal basePrice) { this.basePrice = basePrice; }

    /** Nightly price on a date. Seasonal rates are applied by the repository before this call. */
    public BigDecimal priceFor(LocalDate date) { return basePrice; }

    public BigDecimal totalPrice(DateRange range) {
        return basePrice.multiply(BigDecimal.valueOf(range.nights()));
    }

}
