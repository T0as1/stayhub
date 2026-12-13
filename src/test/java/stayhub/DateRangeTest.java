package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import stayhub.model.DateRange;

class DateRangeTest {
    private static DateRange r(String in, String out) { return new DateRange(LocalDate.parse(in), LocalDate.parse(out)); }

    @Test void countsNights() { assertEquals(3, r("2026-12-01", "2026-12-04").nights()); }

    @Test void checkoutMustBeAfterCheckin() {
        assertThrows(IllegalArgumentException.class, () -> r("2026-12-01", "2026-12-01"));
        assertThrows(IllegalArgumentException.class, () -> r("2026-12-05", "2026-12-01"));
    }

    @Test void overlappingRangesAreDetected() {
        assertTrue(r("2026-12-01", "2026-12-05").overlaps(r("2026-12-04", "2026-12-08")));
        assertTrue(r("2026-12-01", "2026-12-10").overlaps(r("2026-12-03", "2026-12-04")));
    }

    @Test void backToBackStaysDoNotOverlap() {
        assertFalse(r("2026-12-01", "2026-12-05").overlaps(r("2026-12-05", "2026-12-08")));
        assertFalse(r("2026-12-05", "2026-12-08").overlaps(r("2026-12-01", "2026-12-05")));
    }
}
