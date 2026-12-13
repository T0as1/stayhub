package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import stayhub.model.*;

/** The rules of UC-13 Write review and UC-37 Submit complaint that belong to the guest. */
class GuestTest {
    private static final LocalDateTime NOW = LocalDateTime.parse("2026-12-15T10:00:00");
    private final Guest guest = new Guest(1, "Alice", "alice@test.com", "0100", "x", Role.GUEST, true, null);

    private static Reservation stay(long guestId, ReservationStatus status) {
        return new Reservation(7, guestId, 3, new DateRange(LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12")), 2, status, null,
                new BigDecimal("800.00"), BookingSource.ONLINE, new FlexiblePolicy(), null, null);
    }

    @Test void aCompletedStayCanBeReviewed() {
        Review review = guest.writeReview(stay(1, ReservationStatus.COMPLETED), 5, "Very clean");
        assertEquals(5, review.getRating());
        assertEquals(7, review.getReservationId());
        assertEquals(3, review.getHotelId());
        assertEquals(1, review.getGuestId());
        assertFalse(review.isHidden());
    }

    @Test void onlyAnOwnCompletedStayCanBeReviewed() {
        assertThrows(IllegalStateException.class, () -> guest.writeReview(stay(1, ReservationStatus.CONFIRMED), 5, "Too early"));
        assertThrows(IllegalArgumentException.class, () -> guest.writeReview(stay(2, ReservationStatus.COMPLETED), 5, "Not mine"));
    }

    @Test void theRatingMustBeFromOneToFive() {
        assertThrows(IllegalArgumentException.class, () -> guest.writeReview(stay(1, ReservationStatus.COMPLETED), 0, null));
        assertThrows(IllegalArgumentException.class, () -> guest.writeReview(stay(1, ReservationStatus.COMPLETED), 6, null));
    }

    @Test void aComplaintStartsAsSubmitted() {
        Complaint c = guest.submitComplaint(stay(1, ReservationStatus.CONFIRMED), "The room was not the booked type.", NOW);
        assertEquals(ComplaintStatus.SUBMITTED, c.getStatus());
        assertEquals(7, c.getReservationId());
        assertEquals(NOW, c.getCreatedAt());
    }

    @Test void aComplaintNeedsAnOwnReservationAndTenToOneThousandCharacters() {
        assertThrows(IllegalArgumentException.class, () -> guest.submitComplaint(stay(2, ReservationStatus.CONFIRMED), "The room was not the booked type.", NOW));
        assertThrows(IllegalArgumentException.class, () -> guest.submitComplaint(stay(1, ReservationStatus.CONFIRMED), "Too short", NOW));
        assertThrows(IllegalArgumentException.class, () -> guest.submitComplaint(stay(1, ReservationStatus.CONFIRMED), "x".repeat(1001), NOW));
    }
}
