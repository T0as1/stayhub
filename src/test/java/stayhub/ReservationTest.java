package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import stayhub.model.*;

class ReservationTest {
    private static Reservation res(ReservationStatus status, LocalDateTime hold) {
        return new Reservation(7, 1, 1, new DateRange(LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12")), 2, status, hold,
                new BigDecimal("800.00"), BookingSource.ONLINE, new FlexiblePolicy(), null, null);
    }

    @Test void holdIsValidOnlyWhilePendingAndNotExpired() {
        LocalDateTime now = LocalDateTime.parse("2026-11-01T10:00:00");
        assertTrue(res(ReservationStatus.PENDING, now.plusMinutes(10)).isHoldValid(now));
        assertFalse(res(ReservationStatus.PENDING, now.minusSeconds(1)).isHoldValid(now));
        assertFalse(res(ReservationStatus.CONFIRMED, null).isHoldValid(now));
    }

    @Test void confirmClearsTheHold() {
        Reservation r = res(ReservationStatus.PENDING, LocalDateTime.parse("2026-11-01T10:10:00"));
        r.confirm();
        assertEquals(ReservationStatus.CONFIRMED, r.getStatus());
        assertNull(r.getHoldExpiresAt());
    }

    @Test void illegalTransitionsAreRejected() {
        assertThrows(IllegalStateException.class, () -> res(ReservationStatus.PENDING, null).markCheckedIn());
        assertThrows(IllegalStateException.class, () -> res(ReservationStatus.CANCELLED, null).confirm());
        assertThrows(IllegalStateException.class, () -> res(ReservationStatus.COMPLETED, null).cancel(LocalDateTime.now()));
    }

    @Test void fullLifeCycle() {
        Reservation r = res(ReservationStatus.CONFIRMED, null);
        r.markCheckedIn();
        r.markCompleted();
        assertEquals(ReservationStatus.COMPLETED, r.getStatus());
    }

    @Test void cancellingAPendingReservationRefundsNothing() {
        Reservation r = res(ReservationStatus.PENDING, LocalDateTime.parse("2026-11-01T10:10:00"));
        assertEquals(0, r.cancel(LocalDateTime.parse("2026-11-01T10:01:00")).signum());
        assertEquals(ReservationStatus.CANCELLED, r.getStatus());
    }

    @Test void overlapUsesTheStayDates() {
        Reservation r = res(ReservationStatus.CONFIRMED, null);
        assertTrue(r.overlaps(new DateRange(LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-14"))));
        assertFalse(r.overlaps(new DateRange(LocalDate.parse("2026-12-12"), LocalDate.parse("2026-12-14"))));
        assertEquals(2, r.nights());
    }
}
