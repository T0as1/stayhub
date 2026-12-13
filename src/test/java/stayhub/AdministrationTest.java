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
import stayhub.service.AdminService;
import stayhub.service.ComplaintService;

/** Administration (UC-31, UC-33, UC-34, UC-36) and complaints (UC-38, UC-39) on a real SQLite file. The test day is 2026-11-24. */
class AdministrationTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    private static final LocalDate IN = LocalDate.parse("2026-12-10");
    private static final long DOUBLE = 2;
    @TempDir Path dir;
    private TestApp t;
    private AdminService adminService;
    private ComplaintService complaints;
    private Guest guest;
    private long admin, manager, agent;

    @BeforeEach void start() {
        t = new TestApp(dir);
        adminService = t.app.adminService;
        complaints = t.app.complaintService;
        DemoData.seedUsers(t.app.userRepo);
        guest = t.newGuest("Alice Guest");
        admin = t.app.userRepo.findByEmail("admin@stayhub.test").getId();
        manager = t.app.userRepo.findByEmail("manager@stayhub.test").getId();
        agent = t.app.userRepo.findByEmail("support@stayhub.test").getId();
    }

    private static BigDecimal money(String amount) { return new BigDecimal(amount); }
    private static void refused(org.junit.jupiter.api.function.Executable action) { assertThrows(IllegalArgumentException.class, action); }
    private static void notNow(org.junit.jupiter.api.function.Executable action) { assertThrows(IllegalStateException.class, action); }
    private static void forbidden(org.junit.jupiter.api.function.Executable action) { assertThrows(SecurityException.class, action); }
    private HotelStatus status(long hotelId) { return t.app.hotelRepo.findById(hotelId).getStatus(); }
    private String lastMessage(long userId) { return t.app.notificationService.findNotifications(userId).get(0).getMessage(); }

    private long confirmed(LocalDate in, int nights) {
        Reservation held = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, DOUBLE, 1, new DateRange(in, in.plusDays(nights)), 2, null, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        return held.getId();
    }

    // ---------------------------------------------------------------- UC-31
    @Test void aNewHotelIsApprovedAfterItsManagerSetItUp() {
        Hotel hotel = adminService.createHotel(admin, new Hotel(0, " Delta Lodge ", "Tanta", "Main Street", 3, "Small hotel", HotelStatus.ACTIVE, null));
        assertEquals(HotelStatus.PENDING, hotel.getStatus());                      // whatever the caller asks for
        assertEquals("Delta Lodge", adminService.findHotels(null).get(0).getName());   // Pending hotels come first
        long first = t.app.accountService.createStaff(admin, new RegistrationForm("Mona", "mona@stayhub.test", "0100", "Password1"), Role.MANAGER, hotel.getId()).getId();
        notNow(() -> adminService.approveHotel(admin, hotel.getId()));             // no room type and no room
        RoomType type = t.app.hotelManagementService.saveRoomType(first, new RoomType(0, hotel.getId(), "Double", 2, money("900")));
        notNow(() -> adminService.approveHotel(admin, hotel.getId()));             // no room
        t.app.hotelManagementService.saveRoom(first, new Room(0, hotel.getId(), type.getId(), "1", 1, CleaningStatus.CLEAN, false, true));
        assertNull(t.app.searchService.getHotelDetails(hotel.getId()));
        adminService.approveHotel(admin, hotel.getId());
        assertNotNull(t.app.searchService.getHotelDetails(hotel.getId()));
        assertTrue(lastMessage(first).contains("approved"));
        notNow(() -> adminService.approveHotel(admin, hotel.getId()));
        refused(() -> adminService.createHotel(admin, new Hotel(0, "", "Tanta", "", 3, "", HotelStatus.PENDING, null)));
        refused(() -> adminService.createHotel(admin, new Hotel(0, "Six", "Tanta", "", 6, "", HotelStatus.PENDING, null)));
    }

    @Test void aRejectedHotelStaysRejected() {
        long id = adminService.createHotel(admin, new Hotel(0, "Nope", "Tanta", "", 3, "", HotelStatus.PENDING, null)).getId();
        refused(() -> adminService.rejectHotel(admin, id, " "));
        adminService.rejectHotel(admin, id, "No licence");
        assertEquals(HotelStatus.REJECTED, status(id));
        assertEquals(1, adminService.findHotels(HotelStatus.REJECTED).size());
        notNow(() -> adminService.reinstateHotel(admin, id));
    }

    @Test void aSuspendedHotelIsHiddenButItsReservationsStay() {
        long reservation = confirmed(IN, 1);
        refused(() -> adminService.suspendHotel(admin, 1, null));
        adminService.suspendHotel(admin, 1, "Fire safety check");
        assertNull(t.app.searchService.getHotelDetails(1));
        assertEquals(ReservationStatus.CONFIRMED, t.app.reservationRepo.findById(reservation).getStatus());
        assertTrue(lastMessage(manager).contains("Fire safety check"));
        t.app.hotelManagementService.setPolicy(manager, new StrictPolicy());
        assertEquals(HotelStatus.SUSPENDED, status(1));                            // saving the policy does not touch the status
        adminService.reinstateHotel(admin, 1);
        assertEquals(HotelStatus.ACTIVE, status(1));
    }

    @Test void aHotelWithFutureReservationsCannotBeClosed() {
        long reservation = confirmed(IN, 1);
        notNow(() -> adminService.closeHotel(admin, 1));
        assertEquals(HotelStatus.ACTIVE, status(1));
        t.app.bookingService.cancelReservation(reservation);
        adminService.closeHotel(admin, 1);
        assertEquals(HotelStatus.CLOSED, status(1));
        notNow(() -> adminService.reinstateHotel(admin, 1));
    }

    // ---------------------------------------------------------------- UC-33, UC-34 and UC-36
    @Test void aHiddenReviewIsNotShownAndCanComeBack() {
        long id = t.app.hotelRepo.saveReview(new Review(0, confirmed(IN, 1), 1, guest.getId(), 1, "Rude words", false, null)).getId();
        refused(() -> adminService.setReviewHidden(admin, id, true, ""));
        adminService.setReviewHidden(admin, id, true, "Insult");
        assertEquals(0, t.app.searchService.findReviews(1).size());
        assertTrue(adminService.findReviews().get(0).isHidden());
        adminService.setReviewHidden(admin, id, false, null);
        assertEquals(1, t.app.searchService.findReviews(1).size());
    }

    @Test void newRatesCountForNewInvoicesOnly() {
        long before = confirmed(IN, 1);
        adminService.updateSettings(admin, money("10"), money("12.5"));
        assertEquals(money("308.00"), t.app.bookingService.findInvoice(before).getTaxAmount());
        assertEquals(money("220.00"), t.app.bookingService.findInvoice(confirmed(IN, 1)).getTaxAmount());
        assertEquals(money("12.50"), t.app.hotelRepo.loadSettings().getCommissionRate());
        refused(() -> adminService.updateSettings(admin, money("-1"), money("10")));
        refused(() -> adminService.updateSettings(admin, money("10"), money("100.01")));
        refused(() -> adminService.updateSettings(admin, null, money("10")));
        assertEquals(1, adminService.findAuditEntries("from 14.00 / 10.00 to 10.00 / 12.50", null, null).size());
    }

    @Test void theAuditLogIsFilteredByUserActionEntityAndDate() {
        adminService.suspendHotel(admin, 2, "Check");
        adminService.reinstateHotel(admin, 2);
        LocalDate today = LocalDate.now();                                         // the log uses the real time
        assertEquals("Hotel reinstated", adminService.findAuditEntries("hotel:2", today, today).get(0).getAction());
        assertEquals(2, adminService.findAuditEntries("Platform Admin", null, null).size());
        assertEquals(1, adminService.findAuditEntries("suspended", null, today).size());
        assertEquals(0, adminService.findAuditEntries("hotel:2", today.plusDays(1), null).size());
        assertEquals(0, adminService.findAuditEntries("hotel:2", null, today.minusDays(1)).size());
    }

    @Test void onlyAnAdminAdministrates() {
        for (long user : new long[] { manager, agent, guest.getId() }) {
            forbidden(() -> adminService.createHotel(user, new Hotel(0, "New", "Cairo", "", 3, "", HotelStatus.PENDING, null)));
            forbidden(() -> adminService.suspendHotel(user, 1, "Reason"));
            forbidden(() -> adminService.closeHotel(user, 1));
            forbidden(() -> adminService.setReviewHidden(user, 1, true, "Reason"));
            forbidden(() -> adminService.updateSettings(user, money("1"), money("1")));
        }
    }

    // ---------------------------------------------------------------- UC-38
    private Complaint complain(long reservationId) { return complaints.submitComplaint(guest, reservationId, "The room was too noisy."); }

    @Test void anAgentAnswersAComplaintAndTheGuestClosesIt() {
        long id = complain(confirmed(IN, 1)).getId();
        notNow(() -> complaints.resolve(agent, id, "Sorry."));                     // not opened yet
        assertEquals(ComplaintStatus.IN_REVIEW, complaints.openComplaint(agent, id).getStatus());
        assertEquals(ComplaintStatus.IN_REVIEW, complaints.openComplaint(agent, id).getStatus());
        assertEquals(1, complaints.findPayments(id).size());
        refused(() -> complaints.resolve(agent, id, " "));
        complaints.resolve(agent, id, "We are sorry.");
        assertTrue(lastMessage(guest.getId()).contains("We are sorry."));
        forbidden(() -> complaints.close(t.newGuest("Bob Guest").getId(), id));
        complaints.close(guest.getId(), id);
        assertEquals(0, complaints.findAssigned(agent).size());
        notNow(() -> complaints.close(agent, id));
    }

    @Test void anAgentWorksOnlyOnTheOwnComplaints() {
        long id = complain(confirmed(IN, 1)).getId();
        long other = t.app.accountService.createStaff(admin, new RegistrationForm("Second Agent", "s2@stayhub.test", "0100", "Password1"), Role.SUPPORT, 0).getId();
        assertEquals(0, complaints.findAssigned(other).size());
        forbidden(() -> complaints.openComplaint(other, id));
        forbidden(() -> complaints.resolve(admin, id, "Sorry."));
        forbidden(() -> complaints.issueRefund(guest.getId(), id, money("1"), "Mine"));
        forbidden(() -> complaints.findAssigned(manager));
    }

    @Test void aComplaintWithoutAnAgentGoesToTheFirstAgentWhoAsks() {
        t.app.accountService.setActive(admin, agent, false);
        long id = complain(confirmed(IN, 1)).getId();
        assertEquals(ComplaintStatus.SUBMITTED, t.app.reservationRepo.findComplaint(id).getStatus());
        t.app.accountService.setActive(admin, agent, true);
        assertEquals(List.of(id), complaints.findAssigned(agent).stream().map(Complaint::getId).toList());
        assertEquals(ComplaintStatus.IN_REVIEW, complaints.openComplaint(agent, id).getStatus());
    }

    // ---------------------------------------------------------------- UC-39
    @Test void aManualRefundIsOnTheInvoiceAndIsNotChargedAgain() {
        long reservation = confirmed(LocalDate.parse("2026-11-24"), 1);            // 2200.00 plus 308.00 tax
        long receptionist = t.app.userRepo.findByEmail("reception@stayhub.test").getId();
        t.app.frontDeskService.checkIn(receptionist, reservation);
        long id = complain(reservation).getId();
        complaints.openComplaint(agent, id);
        assertEquals(money("2508.00"), complaints.findRefundable(id));
        Payment refund = complaints.issueRefund(agent, id, money("500"), "We return a part of the price.");
        assertEquals(PaymentStatus.APPROVED, refund.getStatus());
        assertEquals(ComplaintStatus.RESOLVED, complaints.findComplaint(reservation).getStatus());
        assertEquals("We return a part of the price.", complaints.findComplaint(reservation).getResolution());
        assertEquals(money("2008.00"), t.app.bookingService.findInvoice(reservation).getTotal());
        assertEquals(money("308.00"), t.app.bookingService.findInvoice(reservation).getTaxAmount());
        assertEquals(money("0.00"), t.app.invoiceService.buildFinalBill(reservation).getTotal());
        ExtraService breakfast = t.app.frontDeskService.findServices(1).stream().filter(s -> s.getName().equals("Breakfast")).findFirst().orElseThrow();
        t.app.frontDeskService.addService(receptionist, reservation, breakfast.getId(), 1);
        assertEquals(money("285.00"), t.app.invoiceService.buildFinalBill(reservation).getTotal());   // only the breakfast with tax
    }

    @Test void aRefundAfterCheckOutIsOnTheFinalizedInvoice() {
        long reservation = confirmed(LocalDate.parse("2026-11-24"), 1);
        t.app.invoiceService.finalizeInvoice(reservation);
        long id = complain(reservation).getId();
        complaints.openComplaint(agent, id);
        complaints.issueRefund(agent, id, money("2508.00"), "Everything is returned.");
        assertEquals(money("0.00"), t.app.bookingService.findInvoice(reservation).getTotal());
        assertTrue(t.app.bookingService.findInvoice(reservation).isFinalized());
    }

    @Test void aChangeAndACancellationRespectAnEarlierRefund() {
        long reservation = confirmed(IN, 1);
        long id = complain(reservation).getId();
        complaints.openComplaint(agent, id);
        complaints.issueRefund(agent, id, money("508.00"), "Sorry.");
        ChangeRequest longer = new ChangeRequest(new DateRange(IN, IN.plusDays(2)), DOUBLE);
        assertEquals(money("2508.00"), t.app.bookingService.quoteChange(reservation, longer));        // only the second night
        t.app.bookingService.modifyReservation(reservation, longer, GOOD_CARD);
        assertEquals(money("4508.00"), t.app.bookingService.findInvoice(reservation).getTotal());
        assertEquals(money("4508.00"), t.app.bookingService.cancelReservation(reservation));          // never more than was kept
        assertEquals(money("0.00"), t.app.bookingService.findInvoice(reservation).getTotal());
        assertEquals(money("0.00"), t.app.reportService.hotelReport(1, new DateRange(IN, IN.plusDays(5))).revenue());
    }

    @Test void aRefundIsLimitedAndAFailedOneCanBeRepeated() {
        long reservation = confirmed(IN, 1);
        long id = complain(reservation).getId();
        notNow(() -> complaints.issueRefund(agent, id, money("1"), "Too early"));
        complaints.openComplaint(agent, id);
        refused(() -> complaints.issueRefund(agent, id, money("2508.01"), "Too much"));
        refused(() -> complaints.issueRefund(agent, id, money("0"), "Nothing"));
        refused(() -> complaints.issueRefund(agent, id, money("0.001"), "Too fine"));
        refused(() -> complaints.issueRefund(agent, id, money("1"), ""));
        t.app.paymentGateway.setFailRefunds(true);
        assertEquals(PaymentStatus.DECLINED, complaints.issueRefund(agent, id, money("100"), "Sorry.").getStatus());
        assertEquals(ComplaintStatus.IN_REVIEW, complaints.findComplaint(reservation).getStatus());
        assertEquals(money("2508.00"), complaints.findRefundable(id));
        t.app.paymentGateway.setFailRefunds(false);
        complaints.issueRefund(agent, id, money("100"), "Sorry.");
        assertEquals(money("2408.00"), complaints.findRefundable(id));
        notNow(() -> complaints.issueRefund(agent, id, money("100"), "Again"));
    }
}
