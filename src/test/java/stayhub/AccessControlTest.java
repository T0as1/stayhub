package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;

/** What each user may do once the window is open (CR-2, CON-4, CON-5). The other tests check the rules behind each operation. */
class AccessControlTest {
    private static final LocalDate IN = LocalDate.parse("2026-12-10");
    private static final DateRange PERIOD = new DateRange(LocalDate.parse("2026-12-01"), LocalDate.parse("2027-01-01"));
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    @TempDir Path dir;
    private TestApp t;
    private StayHubApp app;
    private final Map<String, Long> ids = new LinkedHashMap<>();
    private Reservation reservation;
    private Complaint complaint;

    @BeforeEach void start() {
        t = new TestApp(dir);
        app = t.app;
        DemoData.seedUsers(app.userRepo);
        Guest guest = t.newGuest("Alice Guest");
        ids.put("guest", guest.getId());
        ids.put("other guest", t.newGuest("Bob Guest").getId());
        for (String name : new String[] { "reception", "housekeeping", "manager", "support", "admin" }) ids.put(name, app.userRepo.findByEmail(name + "@stayhub.test").getId());
        long admin = ids.get("admin");
        ids.put("other reception", app.accountService.createStaff(admin, form("r2@stayhub.test"), Role.RECEPTIONIST, 2).getId());
        ids.put("other manager", app.accountService.createStaff(admin, form("m2@stayhub.test"), Role.MANAGER, 2).getId());
        reservation = hold(guest.getId());
        app.bookingService.confirmAndPay(reservation.getId(), GOOD_CARD);
        reservation = app.reservationRepo.findById(reservation.getId());
        complaint = app.complaintService.submitComplaint(guest, reservation.getId(), "The room was too noisy.");
        ids.put("other support", app.accountService.createStaff(admin, form("s2@stayhub.test"), Role.SUPPORT, 0).getId());
        app.access.enforce();
    }

    private static RegistrationForm form(String email) { return new RegistrationForm("New Person", email, "0100", "Password1"); }

    private Reservation hold(long guestId) { return app.bookingService.createReservation(guestId, request(guestId)); }
    private static BookingRequest request(long guestId) { return new BookingRequest(guestId, 1, 2, 1, new DateRange(IN, IN.plusDays(1)), 2, null, null); }

    /** Only these users may run the operation. A visitor and everybody else is refused. */
    private void only(Set<String> allowed, Executable operation) {
        app.access.logOut();
        assertThrows(SecurityException.class, operation, "visitor");
        ids.forEach((name, id) -> {
            app.access.logIn(id);
            if (allowed.contains(name)) assertDoesNotThrow(operation, name); else assertThrows(SecurityException.class, operation, name);
        });
    }

    @Test void aGuestSeesOnlyTheOwnReservations() {
        long id = reservation.getId(), guest = ids.get("guest");
        only(Set.of("guest"), () -> app.bookingService.findReservations(guest));
        only(Set.of("guest"), () -> app.bookingService.quoteRefund(id));
        only(Set.of("guest"), () -> app.bookingService.quoteChange(id, new ChangeRequest(new DateRange(IN, IN.plusDays(2)), 2)));
        only(Set.of("guest", "reception"), () -> app.bookingService.findInvoice(id));
        only(Set.of("guest", "reception"), () -> app.bookingService.previewInvoice(id));
        only(Set.of("guest"), () -> app.complaintService.findComplaint(id));
    }

    @Test void nobodyElseChangesAReservation() {
        long id = reservation.getId(), guest = ids.get("guest");
        app.access.logIn(ids.get("other guest"));
        assertThrows(SecurityException.class, () -> app.bookingService.cancelReservation(id));
        assertThrows(SecurityException.class, () -> app.bookingService.modifyReservation(id, new ChangeRequest(new DateRange(IN, IN.plusDays(2)), 2), GOOD_CARD));
        assertThrows(SecurityException.class, () -> hold(guest));
        assertThrows(SecurityException.class, () -> app.bookingService.createReservation(guest, request(guest), BookingSource.WALK_IN));
        app.access.logIn(guest);
        long held = hold(guest).getId();
        app.access.logIn(ids.get("other guest"));
        assertThrows(SecurityException.class, () -> app.bookingService.confirmAndPay(held, GOOD_CARD));
        app.access.logIn(guest);
        app.bookingService.confirmAndPay(held, GOOD_CARD);
        app.bookingService.cancelReservation(id);
        assertEquals(ReservationStatus.CANCELLED, app.reservationRepo.findById(id).getStatus());
    }

    @Test void theFrontDeskSeesOnlyTheOwnHotel() {
        Set<String> desk = Set.of("reception");
        only(desk, () -> app.frontDeskService.findReservations(1, IN));
        only(desk, () -> app.frontDeskService.findArrivals(1, IN));
        only(desk, () -> app.frontDeskService.findDepartures(1, IN));
        only(desk, () -> app.frontDeskService.findGuest(reservation));
        only(desk, () -> app.frontDeskService.findAssignedRooms(reservation));
        only(desk, () -> app.frontDeskService.findServices(1));
        only(desk, () -> app.frontDeskService.findRoomTypes(1));
        only(desk, () -> app.frontDeskService.getFinalBill(reservation.getId()));
        only(Set.of("reception", "housekeeping"), () -> app.frontDeskService.findRooms(1));
    }

    @Test void aReceptionistBooksAWalkIn() {
        long reception = ids.get("reception");
        app.access.logIn(reception);
        LocalDate today = LocalDate.parse("2026-11-24");
        Reservation walkIn = app.frontDeskService.createWalkIn(reception, form("walk@test.com"), new BookingRequest(0, 1, 2, 1, new DateRange(today, today.plusDays(1)), 2, null, null));
        app.frontDeskService.confirmWalkIn(reception, walkIn.getId(), GOOD_CARD);
        app.frontDeskService.checkIn(reception, walkIn.getId());
        assertEquals(ReservationStatus.CHECKED_IN, app.reservationRepo.findById(walkIn.getId()).getStatus());
    }

    @Test void aManagerSeesOnlyTheOwnHotel() {
        Set<String> manager = Set.of("manager");
        only(manager, () -> app.hotelManagementService.findHotel(1));
        only(manager, () -> app.hotelManagementService.findRoomTypes(1));
        only(manager, () -> app.hotelManagementService.findRooms(1));
        only(manager, () -> app.hotelManagementService.findSeasonalRates(2));
        only(manager, () -> app.hotelManagementService.findServices(1));
        only(manager, () -> app.hotelManagementService.findPromotions(1));
        only(manager, () -> app.hotelManagementService.findOpenIssues(1));
        only(manager, () -> app.hotelManagementService.findReviews(1));
        only(Set.of("manager", "admin"), () -> app.reportService.hotelReport(1, PERIOD));
        only(Set.of("manager", "admin"), () -> app.reportService.countByStatus(1, PERIOD));
        only(Set.of("manager", "admin"), () -> app.accountService.findStaff(1));
    }

    @Test void onlyAnAdminSeesThePlatform() {
        Set<String> admin = Set.of("admin");
        only(admin, () -> app.adminService.findHotels(null));
        only(admin, () -> app.adminService.findReviews());
        only(admin, () -> app.adminService.getSettings());
        only(admin, () -> app.adminService.findAuditEntries("", null, null));
        only(admin, () -> app.reportService.platformReport(PERIOD));
        only(admin, () -> app.accountService.findUsers(""));
    }

    @Test void onlyTheAgentOfAComplaintSeesIt() {
        Set<String> agent = Set.of("support");
        long id = complaint.getId();
        only(agent, () -> app.complaintService.findPayments(id));
        only(agent, () -> app.complaintService.findRefundable(id));
        only(agent, () -> app.complaintService.findReservation(complaint));
        only(agent, () -> app.complaintService.findGuest(complaint));
    }

    /** An operation with a user id works only for the user who is logged in, so nobody can use the id of a colleague. */
    @Test void nobodyActsInTheNameOfSomebodyElse() {
        app.access.logIn(ids.get("guest"));
        assertThrows(SecurityException.class, () -> app.accountService.updateProfile(ids.get("admin"), "Hacked", ""));
        assertThrows(SecurityException.class, () -> app.accountService.changePassword(ids.get("admin"), "Password1", "Password2"));
        assertThrows(SecurityException.class, () -> app.accountService.createStaff(ids.get("admin"), form("x@test.com"), Role.ADMIN, 0));
        assertThrows(SecurityException.class, () -> app.accountService.setActive(ids.get("admin"), ids.get("manager"), false));
        assertThrows(SecurityException.class, () -> app.adminService.updateSettings(ids.get("admin"), BigDecimal.ONE, BigDecimal.ONE));
        assertThrows(SecurityException.class, () -> app.frontDeskService.checkIn(ids.get("reception"), reservation.getId()));
        assertThrows(SecurityException.class, () -> app.hotelManagementService.setPolicy(ids.get("manager"), new NonRefundablePolicy()));
        assertThrows(SecurityException.class, () -> app.complaintService.openComplaint(ids.get("support"), complaint.getId()));
        assertThrows(SecurityException.class, () -> app.complaintService.close(ids.get("support"), complaint.getId()));
        Guest other = (Guest) app.userRepo.findById(ids.get("other guest"));
        assertThrows(SecurityException.class, () -> app.complaintService.submitComplaint(other, reservation.getId(), "Not my name at all."));
        assertThrows(SecurityException.class, () -> app.bookingService.writeReview(other, reservation.getId(), 5, "Not my name."));
    }

    @Test void aDeactivatedUserLosesTheAccessAtOnce() {
        app.access.logIn(ids.get("reception"));
        app.frontDeskService.findRoomTypes(1);
        User receptionist = app.userRepo.findById(ids.get("reception"));
        receptionist.setActive(false);
        app.userRepo.save(receptionist);
        assertThrows(SecurityException.class, () -> app.frontDeskService.findRoomTypes(1));
    }

    @Test void aVisitorCanSearchAndRegister() {
        app.access.logOut();
        assertEquals(1, app.searchService.searchHotels(new SearchCriteria("Cairo", new DateRange(IN, IN.plusDays(1)), 2, null, null, 0, null, "price")).size());
        assertNotNull(app.searchService.getHotelDetails(1));
        app.accountService.register(form("visitor@test.com"));
        assertNotNull(app.accountService.login("visitor@test.com", "Password1"));
        app.accountService.resetPassword("visitor@test.com");
    }
}
