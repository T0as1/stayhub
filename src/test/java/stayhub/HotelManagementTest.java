package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;
import stayhub.service.HotelManagementService;

/**
 * Hotel configuration (UC-24 to UC-27), staff (UC-28), reports (UC-29, UC-35) and review replies (UC-30) on a real SQLite file.
 * The test day is 2026-11-24. Hotel 1 has six rooms and the double room type 2 at 2200.00. The commission is 10 percent.
 */
class HotelManagementTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    private static final LocalDate IN = LocalDate.parse("2026-12-10");
    private static final long DOUBLE = 2, SUITE = 3, OTHER_HOTEL_TYPE = 4;
    @TempDir Path dir;
    private TestApp t;
    private HotelManagementService management;
    private Guest guest;
    private long manager, receptionist, admin;

    @BeforeEach void start() {
        t = new TestApp(dir);
        management = t.app.hotelManagementService;
        DemoData.seedUsers(t.app.userRepo);
        guest = t.newGuest("Alice Guest");
        manager = t.app.userRepo.findByEmail("manager@stayhub.test").getId();
        receptionist = t.app.userRepo.findByEmail("reception@stayhub.test").getId();
        admin = t.app.userRepo.findByEmail("admin@stayhub.test").getId();
    }

    private static BigDecimal money(String amount) { return new BigDecimal(amount); }
    private static DateRange stay(LocalDate in, int nights) { return new DateRange(in, in.plusDays(nights)); }
    private static void refused(org.junit.jupiter.api.function.Executable action) { assertThrows(IllegalArgumentException.class, action); }

    private Reservation confirmed(LocalDate in, int nights, long type) {
        Reservation held = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, type, 1, stay(in, nights), 2, null, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        return t.app.reservationRepo.findById(held.getId());
    }

    // ---------------------------------------------------------------- UC-24: room types and rooms
    @Test void aManagerAddsAndChangesRoomTypes() {
        RoomType saved = management.saveRoomType(manager, new RoomType(0, 1, " Family ", 5, money("3000")));
        assertEquals("Family", saved.getName());
        saved.setBasePrice(money("3100"));
        management.saveRoomType(manager, saved);
        assertEquals(money("3100.00"), management.findRoomTypes(1).stream().filter(type -> type.getId() == saved.getId()).findFirst().orElseThrow().getBasePrice());
        refused(() -> management.saveRoomType(manager, new RoomType(0, 1, "double", 2, money("1"))));       // the name exists
        refused(() -> management.saveRoomType(manager, new RoomType(0, 1, "", 2, money("1"))));
        refused(() -> management.saveRoomType(manager, new RoomType(0, 1, "Tiny", 0, money("1"))));
        refused(() -> management.saveRoomType(manager, new RoomType(0, 1, "Free", 2, money("0"))));
        refused(() -> management.saveRoomType(manager, new RoomType(OTHER_HOTEL_TYPE, 1, "Stolen", 2, money("1"))));
    }

    @Test void aManagerAddsAndChangesRooms() {
        Room added = management.saveRoom(manager, new Room(0, 1, DOUBLE, " 204 ", 2, CleaningStatus.CLEAN, false, true));
        assertEquals("204", added.getNumber());
        assertEquals(4, t.app.searchService.countFreeRooms(management.findRoomTypes(1).stream().filter(type -> type.getId() == DOUBLE).findFirst().orElseThrow(), stay(IN, 1)));
        management.saveRoom(manager, new Room(added.getId(), 1, DOUBLE, "205", 3, CleaningStatus.DIRTY, true, true));
        Room stored = t.app.roomRepo.findById(added.getId());
        assertEquals("205", stored.getNumber());
        assertTrue(stored.isReadyForCheckIn());                                    // saving a room never changes its physical status
        refused(() -> management.saveRoom(manager, new Room(0, 1, DOUBLE, "201", 2, CleaningStatus.CLEAN, false, true)));
        refused(() -> management.saveRoom(manager, new Room(0, 1, OTHER_HOTEL_TYPE, "206", 2, CleaningStatus.CLEAN, false, true)));
        refused(() -> management.saveRoom(manager, new Room(added.getId(), 1, SUITE, "205", 3, CleaningStatus.CLEAN, false, true)));
    }

    @Test void onlyARoomWithoutReservationsCanBeDeactivated() {
        long booked = confirmed(IN, 2, DOUBLE).getRooms().get(0).getRoomId();
        assertThrows(IllegalStateException.class, () -> management.deactivateRoom(manager, booked));
        management.deactivateRoom(manager, 5);
        Room room = t.app.roomRepo.findById(5);
        assertFalse(room.isActive());
        room.setActive(true);
        management.saveRoom(manager, room);
        assertTrue(t.app.roomRepo.findById(5).isActive());
        Room inUse = t.app.roomRepo.findById(booked);
        inUse.setActive(false);
        assertThrows(IllegalStateException.class, () -> management.saveRoom(manager, inUse));   // the same rule through saveRoom
    }

    // ---------------------------------------------------------------- UC-24: seasonal rates
    @Test void aSeasonalRateIsThePriceEverywhere() {
        management.setSeasonalRate(manager, DOUBLE, stay(IN, 10), money("3000"));
        assertEquals(money("6000.00"), confirmed(IN.plusDays(9), 2, DOUBLE).getTotalPrice());   // the rate of the check-in day counts for the whole stay
        assertEquals(money("2200.00"), confirmed(IN.plusDays(10), 1, DOUBLE).getTotalPrice());  // the first day after the season
        assertEquals(money("3000.00"), t.app.searchService.findRoomTypes(1, stay(IN, 1)).get(1).getBasePrice());
        assertEquals(money("2200.00"), t.app.searchService.findRoomTypes(1).get(1).getBasePrice());
        assertEquals(1, search(stay(IN, 1), "2900", "3100"));
        assertEquals(0, search(stay(IN, 1), "2000", "2500"));
        assertEquals(1, search(stay(IN.minusDays(2), 1), "2000", "2500"));
    }

    private int search(DateRange range, String min, String max) {
        return t.app.searchService.searchHotels(new SearchCriteria("Cairo", range, 2, money(min), money(max), 0, null, "price")).size();
    }

    @Test void aChangeIntoASeasonCostsTheSeasonalRate() {
        Reservation r = confirmed(IN.minusDays(3), 1, DOUBLE);
        management.setSeasonalRate(manager, DOUBLE, stay(IN, 10), money("3000"));
        ChangeRequest change = new ChangeRequest(stay(IN, 1), DOUBLE);
        assertEquals(money("912.00"), t.app.bookingService.quoteChange(r.getId(), change));      // 800.00 plus 14 percent tax
        Reservation changed = t.app.bookingService.modifyReservation(r.getId(), change, GOOD_CARD);
        assertEquals(money("3000.00"), changed.getRooms().get(0).getNightlyRate());
        assertEquals(money("3000.00"), changed.getTotalPrice());
    }

    @Test void seasonsDoNotOverlap() {
        management.setSeasonalRate(manager, DOUBLE, stay(IN, 10), money("3000"));
        refused(() -> management.setSeasonalRate(manager, DOUBLE, stay(IN.plusDays(9), 5), money("2500")));
        management.setSeasonalRate(manager, DOUBLE, stay(IN.plusDays(10), 5), money("2500"));    // directly after the first season
        management.setSeasonalRate(manager, DOUBLE, stay(IN, 10), money("3200"));                // the same season gets a new price
        assertEquals(List.of(money("3200.00"), money("2500.00")), List.copyOf(management.findSeasonalRates(DOUBLE).values()));
        refused(() -> management.setSeasonalRate(manager, DOUBLE, stay(IN.plusDays(30), 1), money("0")));
        refused(() -> management.setSeasonalRate(manager, OTHER_HOTEL_TYPE, stay(IN, 1), money("100")));
    }

    // ---------------------------------------------------------------- UC-24: maintenance
    @Test void closingAnIssueReturnsTheRoomAsDirty() {
        long housekeeper = t.app.userRepo.findByEmail("housekeeping@stayhub.test").getId();
        MaintenanceIssue issue = t.app.frontDeskService.reportIssue(housekeeper, 6, "The shower leaks.");
        assertEquals("The shower leaks.", management.findOpenIssues(1).get(0).getDescription());
        assertEquals(0, management.findOpenIssues(2).size());
        management.closeIssue(manager, issue.getId());
        assertEquals(CleaningStatus.DIRTY, t.app.roomRepo.findById(6).getCleaningStatus());
        assertEquals(0, management.findOpenIssues(1).size());
        assertThrows(IllegalStateException.class, () -> management.closeIssue(manager, issue.getId()));
    }

    // ---------------------------------------------------------------- UC-25 to UC-27
    @Test void anInactiveServiceIsNotSold() {
        ExtraService spa = management.saveService(manager, new ExtraService(0, 1, " Spa ", money("500"), true));
        assertEquals(3, t.app.frontDeskService.findServices(1).size());
        spa.setActive(false);
        management.saveService(manager, spa);
        assertEquals(2, t.app.frontDeskService.findServices(1).size());
        assertEquals(3, management.findServices(1).size());
        refused(() -> management.saveService(manager, new ExtraService(0, 1, "", money("500"), true)));
        refused(() -> management.saveService(manager, new ExtraService(0, 1, "Debt", money("-1"), true)));
        refused(() -> management.saveService(manager, new ExtraService(3, 1, "Laundry of hotel 2", money("1"), true)));
    }

    @Test void promotionsAreValidatedAndCanBeStopped() {
        Promotion promotion = management.savePromotion(manager, new Promotion(0, 1, "WINTER20", 20, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-31"), true));
        assertNotNull(t.app.hotelRepo.findPromotion(1, "winter20", IN));
        promotion.setActive(false);
        management.savePromotion(manager, promotion);
        assertNull(t.app.hotelRepo.findPromotion(1, "winter20", IN));
        refused(() -> management.savePromotion(manager, new Promotion(promotion.getId(), 1, "SUMMER", 20, IN, IN, true)));
        refused(() -> management.savePromotion(manager, new Promotion(0, 1, "welcome10", 5, IN, IN, true)));        // the code exists
        refused(() -> management.savePromotion(manager, new Promotion(0, 1, "A B", 5, IN, IN, true)));
        refused(() -> management.savePromotion(manager, new Promotion(0, 1, "FREE", 101, IN, IN, true)));
        refused(() -> management.savePromotion(manager, new Promotion(0, 1, "BACK", 5, IN, IN.minusDays(1), true)));
    }

    @Test void aFreeStayCanBeBookedAndCancelled() {
        management.savePromotion(manager, new Promotion(0, 1, "FREE", 100, LocalDate.parse("2026-11-01"), LocalDate.parse("2026-12-31"), true));
        Reservation held = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, DOUBLE, 1, stay(IN, 1), 2, "FREE", null));
        assertEquals(money("0.00"), t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD).getTotal());
        assertEquals(money("0.00"), t.app.bookingService.cancelReservation(held.getId()));
    }

    @Test void aNewPolicyCountsOnlyForNewReservations() {
        Reservation before = confirmed(IN, 1, DOUBLE);
        management.setPolicy(manager, new NonRefundablePolicy());
        assertEquals("FLEXIBLE", t.app.reservationRepo.findById(before.getId()).getPolicy().type());
        assertEquals("NON_REFUNDABLE", confirmed(IN, 1, DOUBLE).getPolicy().type());
        assertEquals("NON_REFUNDABLE", management.findHotel(1).getPolicy().type());
        refused(() -> management.setPolicy(manager, new StrictPolicy(-1, BigDecimal.TEN)));
    }

    // ---------------------------------------------------------------- UC-28
    private static RegistrationForm form(String email) { return new RegistrationForm("New Person", email, "0100", "Password1"); }

    @Test void aManagerCreatesOnlyFrontDeskAndHousekeepingStaffOfTheOwnHotel() {
        User created = t.app.accountService.createStaff(manager, form("new@stayhub.test"), Role.RECEPTIONIST, 1);
        assertTrue(((HotelStaff) t.app.accountService.login("new@stayhub.test", "Password1")).worksAt(1));
        assertThrows(SecurityException.class, () -> t.app.accountService.createStaff(manager, form("a@stayhub.test"), Role.RECEPTIONIST, 2));
        assertThrows(SecurityException.class, () -> t.app.accountService.createStaff(manager, form("a@stayhub.test"), Role.MANAGER, 1));
        assertThrows(SecurityException.class, () -> t.app.accountService.createStaff(receptionist, form("a@stayhub.test"), Role.HOUSEKEEPING, 1));
        refused(() -> t.app.accountService.createStaff(manager, form("new@stayhub.test"), Role.RECEPTIONIST, 1));
        t.app.accountService.setActive(manager, created.getId(), false);
        refused(() -> t.app.accountService.login("new@stayhub.test", "Password1"));
        assertThrows(SecurityException.class, () -> t.app.accountService.setActive(manager, admin, false));
    }

    @Test void anAdminCreatesEveryStaffRole() {
        assertEquals(Role.SUPPORT, t.app.accountService.createStaff(admin, form("s@stayhub.test"), Role.SUPPORT, 0).getRole());
        refused(() -> t.app.accountService.createStaff(admin, form("m@stayhub.test"), Role.MANAGER, 0));      // a manager needs a hotel
        refused(() -> t.app.accountService.createStaff(admin, form("g@stayhub.test"), Role.GUEST, 0));
        refused(() -> t.app.accountService.setActive(admin, admin, false));                                   // the own account
        long second = t.app.accountService.createStaff(admin, form("a2@stayhub.test"), Role.ADMIN, 0).getId();
        t.app.accountService.setActive(second, admin, false);
        assertThrows(SecurityException.class, () -> t.app.accountService.setActive(admin, second, false));    // deactivated users may do nothing
    }

    // ---------------------------------------------------------------- UC-29 and UC-35
    @Test void theReportCountsNightsMoneyAndCancellations() {
        DateRange december = new DateRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2027-01-01"));
        confirmed(IN, 3, DOUBLE);                                                  // 6600.00
        confirmed(LocalDate.parse("2026-11-30"), 2, DOUBLE);                       // one night in December, money in November
        t.app.bookingService.cancelReservation(confirmed(IN, 1, SUITE).getId());   // refunded in full
        t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, SUITE, 1, stay(IN, 1), 2, null, null));   // never paid
        Report report = t.app.reportService.hotelReport(1, december);
        assertEquals(4.0 / (6 * 31), report.occupancyRate(), 1e-9);
        assertEquals(money("7524.00"), report.revenue());                            // charges minus refunds, with 14 percent tax
        assertEquals(money("660.00"), report.commission());
        assertEquals(2, report.reservationCount());
        assertEquals(1, report.cancelledCount());
        assertEquals(LocalDate.parse("2026-12-31"), report.to());
        assertEquals(0, t.app.reportService.hotelReport(2, december).reservationCount());
        Report platform = t.app.reportService.platformReport(december);
        assertEquals(money("7524.00"), platform.revenue());
        assertEquals(java.util.Map.of(ReservationStatus.CONFIRMED, 1, ReservationStatus.CANCELLED, 1), t.app.reportService.countByStatus(1, december));
        assertEquals(4.0 / (14 * 31), platform.occupancyRate(), 1e-9);
    }

    // ---------------------------------------------------------------- UC-30
    @Test void aReplyIsShownAndTheGuestIsNotified() {
        Review review = t.app.hotelRepo.saveReview(new Review(0, confirmed(IN, 1, DOUBLE).getId(), 1, guest.getId(), 4, "Nice", false, null));
        refused(() -> management.replyToReview(manager, review.getId(), " "));
        management.replyToReview(manager, review.getId(), "Thank you.");
        assertEquals("Thank you.", management.findReviews(1).get(0).getManagerReply());
        assertTrue(t.app.notificationService.findNotifications(guest.getId()).get(0).getMessage().contains("Thank you."));
        Review hidden = t.app.hotelRepo.findReview(review.getId());
        hidden.hide();
        t.app.hotelRepo.saveReview(hidden);
        assertEquals(0, management.findReviews(1).size());
        assertThrows(IllegalStateException.class, () -> management.replyToReview(manager, review.getId(), "Again"));
    }

    // ---------------------------------------------------------------- permissions
    @Test void onlyTheManagerOfTheHotelChangesIt() {
        long other = t.app.accountService.createStaff(admin, form("m2@stayhub.test"), Role.MANAGER, 2).getId();
        for (long user : new long[] { other, receptionist, admin, guest.getId() }) {
            assertThrows(SecurityException.class, () -> management.saveRoomType(user, new RoomType(0, 1, "New", 2, money("1"))));
            assertThrows(SecurityException.class, () -> management.saveRoom(user, new Room(0, 1, DOUBLE, "900", 9, CleaningStatus.CLEAN, false, true)));
            assertThrows(SecurityException.class, () -> management.deactivateRoom(user, 5));
            assertThrows(SecurityException.class, () -> management.saveService(user, new ExtraService(0, 1, "New", money("1"), true)));
            assertThrows(SecurityException.class, () -> management.savePromotion(user, new Promotion(0, 1, "NEW", 5, IN, IN, true)));
        }
        refused(() -> management.setSeasonalRate(other, DOUBLE, stay(IN, 1), money("1")));
        assertThrows(SecurityException.class, () -> management.setPolicy(receptionist, new NonRefundablePolicy()));
        assertThrows(SecurityException.class, () -> management.setPolicy(admin, new NonRefundablePolicy()));
    }
}
