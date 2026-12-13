package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import stayhub.model.*;

/** Refund rules of the four policies (Figure 10.5). Check-in time is 14:00. */
class CancellationPolicyTest {
    private static Reservation res(CancellationPolicy p) {
        return new Reservation(1, 1, 1, new DateRange(LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-13")), 2, ReservationStatus.CONFIRMED, null,
                new BigDecimal("1000.00"), BookingSource.ONLINE, p, null, null);
    }
    private static LocalDateTime t(String s) { return LocalDateTime.parse(s); }

    @Test void flexibleRefundsEverythingWhileCancellationIsFree() {
        assertEquals(new BigDecimal("1000.00"), new FlexiblePolicy().calculateRefund(res(new FlexiblePolicy()), t("2026-12-09T14:00:00")));   // exactly 24 h before
        assertEquals(new BigDecimal("1000.00"), new FlexiblePolicy().calculateRefund(res(new FlexiblePolicy()), t("2026-12-01T09:00:00")));
    }

    @Test void flexibleKeepsTenPercentAfterTheFreePeriod() {
        FlexiblePolicy p = new FlexiblePolicy();
        assertEquals(new BigDecimal("900.00"), p.calculateRefund(res(p), t("2026-12-09T14:01:00")));
    }

    @Test void moderateUses72HoursAndFiftyPercent() {
        ModeratePolicy p = new ModeratePolicy();
        assertEquals(new BigDecimal("1000.00"), p.calculateRefund(res(p), t("2026-12-07T14:00:00")));
        assertEquals(new BigDecimal("500.00"), p.calculateRefund(res(p), t("2026-12-07T14:01:00")));
    }

    @Test void strictKeepsEverythingInTheLastSevenDays() {
        StrictPolicy p = new StrictPolicy();
        assertEquals(new BigDecimal("1000.00"), p.calculateRefund(res(p), t("2026-12-03T14:00:00")));
        assertEquals(new BigDecimal("0.00"), p.calculateRefund(res(p), t("2026-12-03T14:01:00")));
    }

    @Test void nonRefundableNeverRefunds() {
        NonRefundablePolicy p = new NonRefundablePolicy();
        assertEquals(0, p.calculateRefund(res(p), t("2026-01-01T00:00:00")).signum());
        assertEquals(new BigDecimal("1000.00"), p.penaltyFor(res(p)));
    }

    @Test void policyValuesAreValidated() {
        assertThrows(IllegalArgumentException.class, () -> new ModeratePolicy(-1, BigDecimal.TEN));
        assertThrows(IllegalArgumentException.class, () -> new ModeratePolicy(24, new BigDecimal("101")));
    }

    @Test void factoryBuildsThePolicyOfAStoredType() {
        assertEquals("STRICT", CancellationPolicy.of("STRICT", 168, 100).type());
        assertThrows(IllegalArgumentException.class, () -> CancellationPolicy.of("UNKNOWN", 1, 1));
    }
}
