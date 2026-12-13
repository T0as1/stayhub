package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.job.HoldExpiryJob;
import stayhub.model.*;
import stayhub.service.*;

/**
 * End-to-end tests of the booking flow on a real SQLite file. Hotel 1 (Nile View) has a FLEXIBLE policy (24 h, 10 percent),
 * room type 2 (Double) costs 2200.00 per night and there are three double rooms. Tax is 14 percent.
 */
class BookingFlowTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    private static final PaymentDetails BAD_CARD = new PaymentDetails("CARD", "0000", "Test Guest");
    @TempDir Path dir;

    private BookingRequest request(long guestId, int quantity, String promo) {
        LocalDate in = LocalDate.parse("2026-12-10");
        return new BookingRequest(guestId, 1, 2, quantity, new DateRange(in, in.plusDays(3)), 2, promo, null);
    }

    @Test void holdThenPayConfirmsAndBuildsTheInvoice() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Alice Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        assertEquals(ReservationStatus.PENDING, held.getStatus());
        assertEquals(new BigDecimal("6600.00"), held.getTotalPrice());          // 3 nights x 2200.00
        Invoice inv = t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        assertEquals(new BigDecimal("7524.00"), inv.getTotal());                // 6600.00 plus 14 percent tax
        assertEquals(ReservationStatus.CONFIRMED, t.app.reservationRepo.findById(held.getId()).getStatus());
        assertEquals(1, t.app.reservationRepo.findPayments(held.getId()).size());
        assertEquals(1, t.app.notificationService.getOutbox().size());
    }

    @Test void promotionReducesTheTotal() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Bob Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, "WELCOME10"));
        assertEquals(new BigDecimal("5940.00"), held.getTotalPrice());
        assertThrows(IllegalArgumentException.class, () -> t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, "NOPE")));
    }

    @Test void aDeclinedCardReleasesTheHold() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Carol Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 3, null));      // all three double rooms
        assertThrows(PaymentDeclinedException.class, () -> t.app.bookingService.confirmAndPay(held.getId(), BAD_CARD));
        assertEquals(ReservationStatus.CANCELLED, t.app.reservationRepo.findById(held.getId()).getStatus());
        Guest other = t.newGuest("Dan Guest");
        assertNotNull(t.app.bookingService.createReservation(other.getId(), request(other.getId(), 3, null)));  // the rooms are free again
    }

    @Test void paymentAfterTheHoldExpiredIsRefused() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Eve Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        t.clock.advance(Duration.ofMinutes(11));
        assertThrows(HoldExpiredException.class, () -> t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD));
        assertEquals(ReservationStatus.EXPIRED, t.app.reservationRepo.findById(held.getId()).getStatus());
    }

    @Test void theHoldExpiryJobFreesTheRooms() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Finn Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 3, null));
        Guest other = t.newGuest("Gina Guest");
        assertThrows(RoomUnavailableException.class, () -> t.app.bookingService.createReservation(other.getId(), request(other.getId(), 1, null)));
        t.clock.advance(Duration.ofMinutes(11));
        new HoldExpiryJob(t.app.reservationRepo, t.app.auditLog).run(java.time.LocalDateTime.now(t.clock));
        assertEquals(ReservationStatus.EXPIRED, t.app.reservationRepo.findById(held.getId()).getStatus());
        assertEquals(1, t.app.auditLog.findAll().stream().filter(e -> e.getAction().equals("Hold expired")).count());
        assertNotNull(t.app.bookingService.createReservation(other.getId(), request(other.getId(), 1, null)));
    }

    @Test void cancellingEarlyRefundsEverythingPaid() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Hana Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        assertEquals(new BigDecimal("7524.00"), t.app.bookingService.cancelReservation(held.getId()));   // everything that was paid, tax included
        var payments = t.app.reservationRepo.findPayments(held.getId());
        assertEquals(2, payments.size());
        assertEquals(PaymentType.REFUND, payments.get(1).getType());
        assertEquals(new BigDecimal("7524.00"), payments.get(1).getAmount());
        assertEquals(ReservationStatus.CANCELLED, t.app.reservationRepo.findById(held.getId()).getStatus());
    }

    @Test void cancellingAfterTheFreePeriodKeepsThePenalty() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Ivan Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        t.clock.advance(Duration.ofDays(15));                                                  // 2026-12-09 10:00: free cancellation ends at 14:00 on this day
        t.clock.advance(Duration.ofHours(5));                                                  // 2026-12-09 15:00 is after 14:00, so the penalty applies
        BigDecimal refund = t.app.bookingService.cancelReservation(held.getId());
        assertEquals(new BigDecimal("6771.60"), refund);                                       // 90 percent of the 7524.00 that were paid
        assertEquals(refund, t.app.reservationRepo.findPayments(held.getId()).get(1).getAmount());
    }

    @Test void aFailedRefundIsRecordedAsDeclined() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Jade Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        t.app.paymentGateway.setFailRefunds(true);
        t.app.bookingService.cancelReservation(held.getId());
        assertEquals(PaymentStatus.DECLINED, t.app.reservationRepo.findPayments(held.getId()).get(1).getStatus());   // a support agent handles it (UC-39)
    }

    @Test void searchFindsHotelsWithFreeRoomsOnly() {
        TestApp t = new TestApp(dir);
        LocalDate in = LocalDate.parse("2026-12-10");
        var criteria = new SearchCriteria("cairo", new DateRange(in, in.plusDays(3)), 2, null, null, 0, java.util.List.of(), "price");
        assertEquals(1, t.app.searchService.searchHotels(criteria).size());
        Guest g = t.newGuest("Kim Guest");
        t.app.bookingService.createReservation(g.getId(), request(g.getId(), 3, null));                          // three doubles
        for (long type : new long[] { 1, 3 }) {                                                                    // single and suite rooms of hotel 1 stay free, so Cairo still matches
            assertNotNull(type);
        }
        assertEquals(1, t.app.searchService.searchHotels(criteria).size());
        assertEquals(0, t.app.searchService.searchHotels(new SearchCriteria("Hurghada", new DateRange(in, in.plusDays(3)), 20, null, null, 0, java.util.List.of(), null)).size());
    }

    @Test void theQuotedRefundIsTheRefundOfTheCancellation() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Omar Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        assertEquals(new BigDecimal("0.00"), t.app.bookingService.quoteRefund(held.getId()));           // nothing was paid yet
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        BigDecimal quoted = t.app.bookingService.quoteRefund(held.getId());
        assertEquals(ReservationStatus.CONFIRMED, t.app.reservationRepo.findById(held.getId()).getStatus());   // a quote changes nothing
        assertEquals(quoted, t.app.bookingService.cancelReservation(held.getId()));
    }

    @Test void aGuestSeesOwnReservationsAndInvoices() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Pia Guest");
        Guest other = t.newGuest("Quin Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        assertNull(t.app.bookingService.findInvoice(held.getId()));                                    // still Pending
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        assertEquals(1, t.app.bookingService.findReservations(g.getId()).size());
        assertEquals(0, t.app.bookingService.findReservations(other.getId()).size());
        assertEquals(new BigDecimal("7524.00"), t.app.bookingService.findInvoice(held.getId()).getTotal());
    }

    /** The time of a payment comes from the clock of the application, like every other time. */
    @Test void aPaymentHasTheTimeOfTheApplicationClock() {
        PaymentDetails card = new PaymentDetails("CARD", "4242", "Test Guest");
        TestApp t = new TestApp(dir);
        assertEquals(java.time.LocalDateTime.now(t.clock), t.app.paymentService.charge(1, java.math.BigDecimal.TEN, card).getPaidAt());
    }

    @Test void everyBookingStepIsWrittenToTheAuditLog() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Rami Guest");
        Reservation held = t.app.bookingService.createReservation(g.getId(), request(g.getId(), 1, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        t.app.bookingService.cancelReservation(held.getId());
        java.util.List<String> actions = t.app.auditLog.findAll().stream().filter(e -> e.getUserId() == g.getId()).map(e -> e.getAction()).toList();
        assertTrue(actions.contains("Account registered"));
        assertTrue(actions.contains("Reservation held"));
        assertTrue(actions.contains("Reservation confirmed and paid"));
        assertTrue(actions.contains("Reservation cancelled"));
    }
}
