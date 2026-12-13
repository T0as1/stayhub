package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.job.NoShowJob;
import stayhub.job.ReminderJob;
import stayhub.model.*;

/** The no-show job (UC-15) and the reminder job (UC-16) on a real SQLite file. The test clock starts on 2026-11-24 at 10:00. */
class JobTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    @TempDir Path dir;

    private Reservation confirmed(TestApp t, Guest g, LocalDate checkIn) {
        BookingRequest req = new BookingRequest(g.getId(), 1, 2, 1, new DateRange(checkIn, checkIn.plusDays(2)), 2, null, null);
        Reservation held = t.app.bookingService.createReservation(g.getId(), req);
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        return held;
    }

    @Test void aGuestWhoDoesNotArriveBecomesANoShowAfterTheCutOffHour() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Omar Late");
        Reservation r = confirmed(t, g, LocalDate.of(2026, 11, 24));
        NoShowJob job = new NoShowJob(t.app.reservationRepo, t.app.notificationService, t.app.auditLog, 23);
        job.run(LocalDateTime.now(t.clock));                                                   // 10:00, before the cut-off hour
        assertEquals(ReservationStatus.CONFIRMED, t.app.reservationRepo.findById(r.getId()).getStatus());
        t.clock.advance(Duration.ofHours(13));                                                 // 23:00
        job.run(LocalDateTime.now(t.clock));
        assertEquals(ReservationStatus.NO_SHOW, t.app.reservationRepo.findById(r.getId()).getStatus());
        assertEquals(1, t.app.auditLog.findAll().stream().filter(e -> e.getAction().equals("No-show marked")).count());
        assertEquals(NotificationType.PENALTY, t.app.notificationService.findNotifications(g.getId()).get(0).getType());
        assertEquals(1, t.app.reservationRepo.findPayments(r.getId()).size());                 // a no-show is not refunded
    }

    @Test void aNoShowReleasesTheRoomAndCanNoLongerBeCancelled() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Omar Late");
        Reservation r = confirmed(t, g, LocalDate.of(2026, 11, 24));
        t.clock.advance(Duration.ofHours(14));
        new NoShowJob(t.app.reservationRepo, t.app.notificationService, t.app.auditLog, 23).run(LocalDateTime.now(t.clock));
        assertThrows(IllegalStateException.class, () -> t.app.bookingService.cancelReservation(r.getId()));
        assertFalse(t.app.reservationRepo.findById(r.getId()).getStatus().blocksRooms());
    }

    @Test void onlyGuestsWhoArriveTomorrowAreReminded() {
        TestApp t = new TestApp(dir);
        Guest tomorrow = t.newGuest("Tara Tomorrow"), later = t.newGuest("Lina Later");
        confirmed(t, tomorrow, LocalDate.of(2026, 11, 25));
        confirmed(t, later, LocalDate.of(2026, 11, 30));
        new ReminderJob(t.app.reservationRepo, t.app.notificationService).run(LocalDateTime.now(t.clock));
        assertEquals(NotificationType.REMINDER, t.app.notificationService.findNotifications(tomorrow.getId()).get(0).getType());
        assertTrue(t.app.notificationService.findNotifications(later.getId()).stream().noneMatch(n -> n.getType() == NotificationType.REMINDER));
    }
}
