package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;
import stayhub.service.PaymentDeclinedException;

/**
 * Search filters, modification (UC-10), reviews (UC-13) and complaints (UC-37) on a real SQLite file.
 * Hotel 1: Single 1500.00 (2 rooms), Double 2200.00 (3 rooms), Suite 4500.00 (1 room). Tax is 14 percent.
 */
class GuestFlowTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    private static final PaymentDetails BAD_CARD = new PaymentDetails("CARD", "0000", "Test Guest");
    private static final LocalDate IN = LocalDate.parse("2026-12-10");
    private static final long SINGLE = 1, DOUBLE = 2, SUITE = 3, OTHER_HOTEL = 4;
    @TempDir Path dir;
    private TestApp t;
    private Guest guest;

    @BeforeEach void start() { t = new TestApp(dir); guest = t.newGuest("Alice Guest"); }

    private static DateRange nights(int count) { return new DateRange(IN, IN.plusDays(count)); }

    private Reservation confirmed(Guest g, int quantity, DateRange range, String promo) {
        Reservation held = t.app.bookingService.createReservation(g.getId(), new BookingRequest(g.getId(), 1, DOUBLE, quantity, range, 2, promo, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        return t.app.reservationRepo.findById(held.getId());
    }

    private Reservation completed(Guest g) {
        Reservation r = confirmed(g, 1, nights(1), null);
        r.markCheckedIn(); t.app.reservationRepo.update(r, ReservationStatus.CONFIRMED);
        r.markCompleted(); t.app.reservationRepo.update(r, ReservationStatus.CHECKED_IN);
        return r;
    }

    // ---------------------------------------------------------------- UC-05 and UC-06
    private int found(int guests, String min, String max, List<Long> amenities) {
        return t.app.searchService.searchHotels(new SearchCriteria(" cairo ", nights(2), guests, min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), 0, amenities, "price")).size();
    }

    @Test void searchFiltersByPriceAndByEveryAmenity() {
        assertEquals(1, found(2, null, null, null));
        assertEquals(1, found(2, "2000", "2500", null));
        assertEquals(0, found(2, "5000", null, null));
        assertEquals(0, found(2, null, "1000", null));
        assertEquals(0, found(3, null, "1500", null));            // only the two single rooms are in this range
        assertEquals(1, found(2, null, null, List.of(1L, 2L)));   // WiFi and pool
        assertEquals(0, found(2, null, null, List.of(1L, 5L)));   // no parking
    }

    @Test void detailsShowAmenitiesAndFreeRooms() {
        assertEquals(3, t.app.searchService.findAmenities(1).size());
        assertEquals(5, t.app.searchService.findAmenities(0).size());
        RoomType type = t.app.searchService.findRoomTypes(1).stream().filter(r -> r.getId() == DOUBLE).findFirst().orElseThrow();
        assertEquals(3, t.app.searchService.countFreeRooms(type, nights(2)));
        confirmed(guest, 2, nights(2), null);
        assertEquals(1, t.app.searchService.countFreeRooms(type, nights(2)));
        assertEquals(3, t.app.searchService.countFreeRooms(type, new DateRange(IN.plusDays(2), IN.plusDays(4))));
    }

    @Test void thePreviewIsTheInvoiceOfThePayment() {
        Reservation held = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, DOUBLE, 1, nights(3), 2, "WELCOME10", null));
        BigDecimal preview = t.app.bookingService.previewInvoice(held.getId()).getTotal();
        assertNull(t.app.bookingService.findInvoice(held.getId()));
        assertEquals(preview, t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD).getTotal());
    }

    // ---------------------------------------------------------------- UC-10
    @Test void aLongerStayIsChargedAtOnceAndUpdatesTheInvoice() {
        Reservation r = confirmed(guest, 1, nights(2), null);                                  // 4400.00 + tax = 5016.00
        ChangeRequest change = new ChangeRequest(nights(3), DOUBLE);
        assertEquals(new BigDecimal("2508.00"), t.app.bookingService.quoteChange(r.getId(), change));
        assertEquals(nights(2), t.app.reservationRepo.findById(r.getId()).getRange());         // a quote changes nothing
        Reservation changed = t.app.bookingService.modifyReservation(r.getId(), change, GOOD_CARD);
        assertEquals(nights(3), changed.getRange());
        assertEquals(new BigDecimal("6600.00"), changed.getTotalPrice());
        assertEquals(r.getRooms().get(0).getRoomId(), changed.getRooms().get(0).getRoomId());  // the guest keeps the room
        assertEquals(new BigDecimal("7524.00"), t.app.bookingService.findInvoice(r.getId()).getTotal());
        assertEquals(new BigDecimal("2508.00"), t.app.reservationRepo.findPayments(r.getId()).get(1).getAmount());
        assertEquals(NotificationType.MODIFICATION, t.app.notificationService.findNotifications(guest.getId()).get(0).getType());
        assertEquals(new BigDecimal("7524.00"), t.app.bookingService.cancelReservation(r.getId()));   // both payments come back
    }

    @Test void otherDatesWithTheSameTotalCostNothing() {
        Reservation r = confirmed(guest, 1, nights(2), null);
        ChangeRequest change = new ChangeRequest(new DateRange(IN.plusDays(1), IN.plusDays(3)), DOUBLE);
        assertEquals(new BigDecimal("0.00"), t.app.bookingService.quoteChange(r.getId(), change));
        t.app.bookingService.modifyReservation(r.getId(), change, null);
        assertEquals(1, t.app.reservationRepo.findPayments(r.getId()).size());
    }

    @Test void thePromotionStillCountsForABetterRoom() {
        Reservation r = confirmed(guest, 1, nights(2), "WELCOME10");                           // 3960.00
        Reservation changed = t.app.bookingService.modifyReservation(r.getId(), new ChangeRequest(nights(2), SUITE), GOOD_CARD);
        assertEquals(new BigDecimal("8100.00"), changed.getTotalPrice());                      // 9000.00 less 10 percent
        assertEquals(new BigDecimal("4500.00"), changed.getRooms().get(0).getNightlyRate());
    }

    private void assertRefused(Class<? extends RuntimeException> reason, Reservation r, DateRange range, long roomTypeId) {
        ChangeRequest change = new ChangeRequest(range, roomTypeId);
        assertThrows(reason, () -> t.app.bookingService.quoteChange(r.getId(), change));
        assertThrows(reason, () -> t.app.bookingService.modifyReservation(r.getId(), change, GOOD_CARD));
    }

    @Test void changesThatAreNotAllowedAreRefused() {
        Reservation r = confirmed(guest, 1, nights(2), null);
        assertRefused(IllegalStateException.class, r, nights(1), DOUBLE);             // lowers the total
        assertRefused(IllegalArgumentException.class, r, nights(2), DOUBLE);          // no change
        assertRefused(IllegalArgumentException.class, r, nights(9), SINGLE);          // a single room for two guests
        assertRefused(IllegalArgumentException.class, r, nights(9), OTHER_HOTEL);
        t.app.bookingService.cancelReservation(r.getId());
        assertRefused(IllegalStateException.class, r, nights(3), DOUBLE);             // no longer Confirmed
    }

    @Test void aChangeNeedsFreeRoomsAndChargesNothingWithoutThem() {
        Reservation r = confirmed(guest, 1, nights(2), null);
        confirmed(t.newGuest("Bob Guest"), 3, new DateRange(IN.plusDays(2), IN.plusDays(4)), null);
        ChangeRequest change = new ChangeRequest(nights(3), DOUBLE);
        assertRefused(RoomUnavailableException.class, r, nights(3), DOUBLE);
        assertThrows(RoomUnavailableException.class, () -> t.app.reservationRepo.applyChange(r.getId(), change, new BigDecimal("6600.00"), LocalDateTime.now(t.clock)));
        assertEquals(1, t.app.reservationRepo.findPayments(r.getId()).size());
        assertEquals(nights(2), t.app.reservationRepo.findById(r.getId()).getRange());
    }

    @Test void aDeclinedPaymentLeavesTheReservationUnchanged() {
        Reservation r = confirmed(guest, 1, nights(2), null);
        assertThrows(PaymentDeclinedException.class, () -> t.app.bookingService.modifyReservation(r.getId(), new ChangeRequest(nights(3), DOUBLE), BAD_CARD));
        Reservation stored = t.app.reservationRepo.findById(r.getId());
        assertEquals(ReservationStatus.CONFIRMED, stored.getStatus());
        assertEquals(nights(2), stored.getRange());
        assertEquals(new BigDecimal("5016.00"), t.app.bookingService.findInvoice(r.getId()).getTotal());
    }

    // ---------------------------------------------------------------- UC-13
    @Test void aCompletedStayGetsOneReview() {
        Reservation r = completed(guest);
        Review review = t.app.bookingService.writeReview(guest, r.getId(), 5, "Great view of the Nile.");
        assertTrue(review.getId() > 0);
        assertEquals("Great view of the Nile.", t.app.searchService.findReviews(1).get(0).getComment());
        assertThrows(IllegalStateException.class, () -> t.app.bookingService.writeReview(guest, r.getId(), 4, "Again"));
        review.hide();
        t.app.hotelRepo.saveReview(review);
        assertEquals(0, t.app.searchService.findReviews(1).size());                            // a hidden review is not shown
        assertEquals(1, t.app.hotelRepo.findReviews(0).size());
    }

    @Test void onlyTheGuestOfACompletedStayCanReviewIt() {
        Reservation r = confirmed(guest, 1, nights(2), null);
        assertThrows(IllegalStateException.class, () -> t.app.bookingService.writeReview(guest, r.getId(), 5, ""));
        Reservation done = completed(guest);
        Guest other = t.newGuest("Bob Guest");
        assertThrows(IllegalArgumentException.class, () -> t.app.bookingService.writeReview(other, done.getId(), 5, ""));
        guest.setActive(false);
        assertThrows(SecurityException.class, () -> t.app.bookingService.writeReview(guest, done.getId(), 5, ""));
    }

    // ---------------------------------------------------------------- UC-37
    @Test void aComplaintGoesToTheAgentWithTheFewestOpenComplaints() {
        DemoData.seedUsers(t.app.userRepo);
        long first = t.app.userRepo.findByEmail("support@stayhub.test").getId();
        long second = t.app.userRepo.save(new SupportAgent(0, "Second Agent", "second@stayhub.test", "0100", "x", Role.SUPPORT, true)).getId();
        Complaint one = t.app.complaintService.submitComplaint(guest, confirmed(guest, 1, nights(1), null).getId(), "The room was too noisy.");
        Complaint two = t.app.complaintService.submitComplaint(guest, confirmed(guest, 1, nights(1), null).getId(), "The shower was broken.");
        assertEquals(ComplaintStatus.ASSIGNED, one.getStatus());
        assertEquals(first, one.getAgentId());
        assertEquals(second, two.getAgentId());
        assertEquals(1, t.app.notificationService.findNotifications(first).size());
    }

    @Test void aReservationHasOneOpenComplaint() {
        long id = confirmed(guest, 1, nights(1), null).getId();
        assertNull(t.app.complaintService.findComplaint(id));
        assertThrows(IllegalArgumentException.class, () -> t.app.complaintService.submitComplaint(guest, id, "Too short"));
        Complaint complaint = t.app.complaintService.submitComplaint(guest, id, "The room was too noisy.");
        assertEquals(ComplaintStatus.SUBMITTED, complaint.getStatus());                        // no support agent exists yet
        assertEquals(complaint.getId(), t.app.complaintService.findComplaint(id).getId());
        assertThrows(IllegalStateException.class, () -> t.app.complaintService.submitComplaint(guest, id, "It is still too noisy."));
        complaint.assignTo(guest.getId()); complaint.open(); complaint.resolve("Sorry."); complaint.close();
        t.app.reservationRepo.saveComplaint(complaint);
        assertEquals("Sorry.", t.app.complaintService.findComplaint(id).getResolution());
        assertNotNull(t.app.complaintService.submitComplaint(guest, id, "It is still too noisy."));
    }
}
