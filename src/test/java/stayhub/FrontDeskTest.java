package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;
import stayhub.service.FrontDeskService;
import stayhub.service.PaymentDeclinedException;

/**
 * Arrivals, check-in, check-out, extra services, walk-ins and housekeeping (UC-17 to UC-23) on a real SQLite file. The test day is
 * 2026-11-24. Hotel 1 has the double rooms 201, 202 and 203 (ids 3 to 5) at 2200.00. Breakfast (service 1) costs 250.00.
 */
class FrontDeskTest {
    private static final PaymentDetails GOOD_CARD = new PaymentDetails("CARD", "4242", "Test Guest");
    private static final PaymentDetails BAD_CARD = new PaymentDetails("CARD", "0000", "Test Guest");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-24");
    private static final long DOUBLE = 2, SUITE = 3, BREAKFAST = 1, LAUNDRY_OF_HOTEL_2 = 3;
    @TempDir Path dir;
    private TestApp t;
    private FrontDeskService desk;
    private Guest guest;
    private long receptionist, housekeeper, otherHotel;

    @BeforeEach void start() {
        t = new TestApp(dir);
        desk = t.app.frontDeskService;
        DemoData.seedUsers(t.app.userRepo);
        guest = t.newGuest("Alice Guest");
        receptionist = t.app.userRepo.findByEmail("reception@stayhub.test").getId();
        housekeeper = t.app.userRepo.findByEmail("housekeeping@stayhub.test").getId();
        otherHotel = t.app.userRepo.save(new Receptionist(0, "Other", "other@stayhub.test", "0100", "x", Role.RECEPTIONIST, true, 2)).getId();
    }

    private Reservation confirmed(LocalDate checkIn, int nights, int quantity) {
        Reservation held = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, DOUBLE, quantity, new DateRange(checkIn, checkIn.plusDays(nights)), 2, null, null));
        t.app.bookingService.confirmAndPay(held.getId(), GOOD_CARD);
        return t.app.reservationRepo.findById(held.getId());
    }

    private Reservation stored(Reservation r) { return t.app.reservationRepo.findById(r.getId()); }
    private Room room(long id) { return t.app.roomRepo.findById(id); }
    private void makeDirty(long roomId) { t.app.roomRepo.updateStatus(roomId, CleaningStatus.DIRTY); }

    // ---------------------------------------------------------------- UC-17 and UC-18
    @Test void arrivalsAndDeparturesOfTheDay() {
        Reservation r = confirmed(TODAY, 1, 1);
        confirmed(TODAY.plusDays(1), 1, 1);
        assertEquals(1, desk.findArrivals(1, TODAY).size());
        assertEquals(0, desk.findArrivals(2, TODAY).size());
        assertEquals(0, desk.findDepartures(1, TODAY.plusDays(1)).size());         // not checked in yet
        desk.checkIn(receptionist, r.getId());
        assertEquals(0, desk.findArrivals(1, TODAY).size());
        assertEquals(1, desk.findDepartures(1, TODAY.plusDays(1)).size());
        assertEquals("Alice Guest", desk.findGuest(r).getName());
    }

    @Test void checkInOccupiesEveryRoomOfTheReservation() {
        Reservation r = confirmed(TODAY, 2, 2);
        Room first = desk.checkIn(receptionist, r.getId());
        assertEquals("201", first.getNumber());
        assertEquals(ReservationStatus.CHECKED_IN, stored(r).getStatus());
        assertEquals(2, desk.findAssignedRooms(stored(r)).stream().filter(Room::isOccupied).count());
        assertThrows(IllegalStateException.class, () -> desk.checkIn(receptionist, r.getId()));
    }

    @Test void aRoomThatIsNotReadyIsReplacedByAFreeCleanRoom() {
        Reservation first = confirmed(TODAY, 2, 1);                                // holds 201
        Reservation second = confirmed(TODAY.plusDays(1), 2, 1);                   // holds 202 from tomorrow
        makeDirty(3);
        assertEquals("203", desk.checkIn(receptionist, first.getId()).getNumber());   // 202 is clean, but the other guest needs it
        assertEquals(5, stored(first).getRooms().get(0).getRoomId());
        assertEquals(4, stored(second).getRooms().get(0).getRoomId());
    }

    @Test void checkInWithoutACleanRoomChangesNothing() {
        Reservation r = confirmed(TODAY, 1, 1);
        for (long id = 3; id <= 5; id++) makeDirty(id);
        assertThrows(IllegalStateException.class, () -> desk.checkIn(receptionist, r.getId()));
        assertEquals(ReservationStatus.CONFIRMED, stored(r).getStatus());
    }

    @Test void checkInIsPossibleOnlyDuringTheStay() {
        Reservation r = confirmed(TODAY.plusDays(1), 1, 1);
        assertThrows(IllegalStateException.class, () -> desk.checkIn(receptionist, r.getId()));
        t.clock.advance(Duration.ofDays(2));
        assertThrows(IllegalStateException.class, () -> desk.checkIn(receptionist, r.getId()));
    }

    @Test void aChangedRoomRollsBackTheWholeCheckIn() {
        Reservation r = confirmed(TODAY, 1, 1);
        Room room = room(3);
        r.markCheckedIn(); room.markOccupied();
        makeDirty(3);                                                              // somebody else was faster
        assertFalse(t.app.reservationRepo.updateWithRooms(r, ReservationStatus.CONFIRMED, java.util.List.of(room)));
        assertEquals(ReservationStatus.CONFIRMED, stored(r).getStatus());
    }

    // ---------------------------------------------------------------- UC-19 and UC-20
    @Test void checkOutWithoutExtrasNeedsNoPayment() {
        Reservation r = confirmed(TODAY, 1, 1);
        desk.checkIn(receptionist, r.getId());
        assertEquals(new BigDecimal("0.00"), desk.getFinalBill(r.getId()).getTotal());
        Invoice receipt = desk.checkOut(receptionist, r.getId(), null);
        assertTrue(receipt.isFinalized());
        assertEquals(new BigDecimal("2508.00"), receipt.getTotal());
        assertEquals(ReservationStatus.COMPLETED, stored(r).getStatus());
        assertEquals(CleaningStatus.DIRTY, room(3).getCleaningStatus());
        assertFalse(room(3).isOccupied());
    }

    @Test void extraServicesAreTaxedAndPaidAtCheckOut() {
        Reservation r = confirmed(TODAY, 1, 1);
        assertThrows(IllegalStateException.class, () -> desk.addService(receptionist, r.getId(), BREAKFAST, 1));   // not checked in
        desk.checkIn(receptionist, r.getId());
        Invoice bill = desk.addService(receptionist, r.getId(), BREAKFAST, 2);
        assertEquals(new BigDecimal("570.00"), bill.getTotal());                   // 500.00 plus 14 percent tax
        assertThrows(IllegalArgumentException.class, () -> desk.addService(receptionist, r.getId(), BREAKFAST, 0));
        assertThrows(IllegalArgumentException.class, () -> desk.addService(receptionist, r.getId(), LAUNDRY_OF_HOTEL_2, 1));
        assertThrows(IllegalArgumentException.class, () -> desk.checkOut(receptionist, r.getId(), null));          // the balance is open
        Invoice receipt = desk.checkOut(receptionist, r.getId(), GOOD_CARD);
        assertEquals(new BigDecimal("3078.00"), receipt.getTotal());
        assertEquals(new BigDecimal("0.00"), desk.getFinalBill(r.getId()).getTotal());
        assertEquals(2, t.app.reservationRepo.findInvoice(r.getId()).getLines().size());                           // payments are not stored as lines
        assertThrows(IllegalStateException.class, () -> t.app.invoiceService.addServiceLine(r.getId(), desk.findServices(1).get(0), 1));   // finalized
    }

    @Test void aDeclinedBalanceKeepsTheGuestCheckedIn() {
        Reservation r = confirmed(TODAY, 1, 1);
        desk.checkIn(receptionist, r.getId());
        desk.addService(receptionist, r.getId(), BREAKFAST, 1);
        assertThrows(PaymentDeclinedException.class, () -> desk.checkOut(receptionist, r.getId(), BAD_CARD));
        assertEquals(ReservationStatus.CHECKED_IN, stored(r).getStatus());
        assertTrue(room(3).isOccupied());
        assertFalse(t.app.reservationRepo.findInvoice(r.getId()).isFinalized());
        assertNotNull(desk.checkOut(receptionist, r.getId(), GOOD_CARD));
    }

    // ---------------------------------------------------------------- UC-21
    private BookingRequest walkIn(long hotelId, long roomTypeId) { return new BookingRequest(0, hotelId, roomTypeId, 1, new DateRange(TODAY, TODAY.plusDays(1)), 2, null, null); }

    @Test void aWalkInGetsAGuestRecordWithoutAPassword() {
        RegistrationForm form = new RegistrationForm("Walter Walk", "walter@test.com", "0100", null);
        Reservation held = desk.createWalkIn(receptionist, form, walkIn(1, SUITE));
        assertEquals(BookingSource.WALK_IN, held.getSource());
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.login("walter@test.com", ""));
        Invoice invoice = desk.confirmWalkIn(receptionist, held.getId(), GOOD_CARD);
        assertEquals(new BigDecimal("5130.00"), invoice.getTotal());
        assertEquals("301", desk.checkIn(receptionist, held.getId()).getNumber());
        long id = held.getGuestId();
        Reservation again = desk.createWalkIn(receptionist, new RegistrationForm("Walter Walk", "WALTER@test.com", "0100", null), walkIn(1, DOUBLE));
        assertEquals(id, again.getGuestId());                                      // the same guest record
    }

    @Test void aWalkInFollowsTheRules() {
        assertThrows(IllegalArgumentException.class, () -> desk.createWalkIn(receptionist, new RegistrationForm("", "a@test.com", "", null), walkIn(1, DOUBLE)));
        assertThrows(IllegalArgumentException.class, () -> desk.createWalkIn(receptionist, new RegistrationForm("A", "no-email", "", null), walkIn(1, DOUBLE)));
        assertThrows(IllegalArgumentException.class, () -> desk.createWalkIn(receptionist, new RegistrationForm("A", "admin@stayhub.test", "", null), walkIn(1, DOUBLE)));
        Reservation online = t.app.bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), 1, DOUBLE, 1, new DateRange(TODAY, TODAY.plusDays(1)), 2, null, null));
        assertThrows(IllegalStateException.class, () -> desk.confirmWalkIn(receptionist, online.getId(), GOOD_CARD));
    }

    // ---------------------------------------------------------------- UC-22 and UC-23
    @Test void housekeepingCleansADirtyRoom() {
        makeDirty(6);
        assertEquals("301", desk.findRooms(1).get(0).getNumber());                 // Dirty rooms first
        assertThrows(IllegalStateException.class, () -> desk.updateCleaningStatus(housekeeper, 6, CleaningStatus.CLEAN));       // not started
        desk.updateCleaningStatus(housekeeper, 6, CleaningStatus.CLEANING);
        desk.updateCleaningStatus(housekeeper, 6, CleaningStatus.CLEAN);
        assertTrue(room(6).isReadyForCheckIn());
        assertThrows(IllegalStateException.class, () -> desk.updateCleaningStatus(housekeeper, 6, CleaningStatus.CLEANING));    // only a Dirty room
        assertThrows(IllegalArgumentException.class, () -> desk.updateCleaningStatus(housekeeper, 6, CleaningStatus.DIRTY));
    }

    @Test void anIssueTakesAVacantRoomOutOfService() {
        MaintenanceIssue issue = desk.reportIssue(housekeeper, 6, " The shower leaks. ");
        assertTrue(issue.getId() > 0);
        assertEquals("The shower leaks.", issue.getDescription());
        assertEquals(CleaningStatus.OUT_OF_SERVICE, room(6).getCleaningStatus());
        assertThrows(IllegalArgumentException.class, () -> desk.reportIssue(housekeeper, 5, " "));
        desk.checkIn(receptionist, confirmed(TODAY, 1, 1).getId());
        assertThrows(IllegalStateException.class, () -> desk.reportIssue(housekeeper, 3, "The lamp is broken."));   // a guest is staying
    }

    // ---------------------------------------------------------------- permissions
    @Test void staffActOnlyInTheirRoleAndHotel() {
        Reservation r = confirmed(TODAY, 1, 1);
        assertThrows(SecurityException.class, () -> desk.checkIn(housekeeper, r.getId()));
        assertThrows(SecurityException.class, () -> desk.checkIn(otherHotel, r.getId()));
        assertThrows(SecurityException.class, () -> desk.checkIn(guest.getId(), r.getId()));
        assertThrows(SecurityException.class, () -> desk.createWalkIn(receptionist, new RegistrationForm("A", "a@test.com", "", null), walkIn(2, 4)));
        assertThrows(SecurityException.class, () -> desk.updateCleaningStatus(receptionist, 3, CleaningStatus.CLEANING));
        assertThrows(SecurityException.class, () -> desk.reportIssue(housekeeper, 7, "A room of another hotel"));
        desk.checkIn(receptionist, r.getId());
        assertThrows(SecurityException.class, () -> desk.addService(otherHotel, r.getId(), BREAKFAST, 1));
        assertThrows(SecurityException.class, () -> desk.checkOut(otherHotel, r.getId(), null));
    }
}
