package stayhub.model;

/** Input of a booking or a walk-in (Figure 10.11). */
public record BookingRequest(long guestId, long hotelId, long roomTypeId, int quantity, DateRange range, int guestCount, String promoCode, String specialRequests) {
    public BookingRequest {
        if (quantity < 1) throw new IllegalArgumentException("Quantity must be at least 1");
        if (guestCount < 1) throw new IllegalArgumentException("Guest count must be at least 1");
    }
}
