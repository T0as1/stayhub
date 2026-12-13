package stayhub.model;

import java.math.BigDecimal;
import java.util.List;

/** Input of the hotel search (Figure 10.11). Optional filters may be null or zero. */
public record SearchCriteria(String city, DateRange range, int guestCount, BigDecimal minPrice, BigDecimal maxPrice, int minStars, List<Long> amenityIds, String sortBy) {
    public SearchCriteria {
        if (city == null || city.isBlank()) throw new IllegalArgumentException("City is required");
        if (guestCount < 1) throw new IllegalArgumentException("Guest count must be at least 1");
        if (amenityIds == null) amenityIds = List.of();
    }
}
