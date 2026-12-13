package stayhub;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import javafx.application.Platform;
import javafx.stage.Stage;
import stayhub.gateway.SimulatedPaymentGateway;
import stayhub.job.*;
import stayhub.model.*;
import stayhub.repository.*;
import stayhub.service.*;
import stayhub.ui.*;

/**
 * The main application object (Figures 9.1 and 9.2). It creates every object once, in the six steps of Table 9.1, and passes
 * each object the collaborators it needs through its constructor. Run with "--demo" for a console walk-through.
 */
public class StayHubApp {
    // step 1
    final Database database;
    // step 2
    final ReservationRepository reservationRepo; final RoomRepository roomRepo; final HotelRepository hotelRepo; final UserRepository userRepo; final AuditLog auditLog;
    // step 3
    final SimulatedPaymentGateway paymentGateway; final PlatformSettings platformSettings;
    // step 4
    final NotificationService notificationService; final PaymentService paymentService; final InvoiceService invoiceService; final AccountService accountService;
    final SearchService searchService; final BookingService bookingService; final FrontDeskService frontDeskService; final HotelManagementService hotelManagementService;
    final AccessControl access; final ComplaintService complaintService; final AdminService adminService; final ReportService reportService;
    // step 5
    final AppWindow window; final AccountUI accountUI; final BookingUI bookingUI; final SearchUI searchUI; final ReservationUI reservationUI; final FrontDeskUI frontDeskUI; final ManagementUI managementUI; final AdminUI adminUI;
    // step 6
    final JobScheduler jobScheduler;

    public StayHubApp(Database database, Clock clock, boolean printNotifications) {
        this.database = database;                                                                                         // 1
        reservationRepo = new ReservationRepository(database); roomRepo = new RoomRepository(database);                  // 2
        hotelRepo = new HotelRepository(database); userRepo = new UserRepository(database); auditLog = new AuditLog(database);
        paymentGateway = new SimulatedPaymentGateway(); platformSettings = hotelRepo.loadSettings();                      // 3
        notificationService = new NotificationService(userRepo, clock, printNotifications);                                              // 4
        access = new AccessControl(userRepo);
        paymentService = new PaymentService(paymentGateway, reservationRepo, clock);
        invoiceService = new InvoiceService(platformSettings, reservationRepo);
        accountService = new AccountService(access, userRepo, notificationService, auditLog, clock);
        searchService = new SearchService(hotelRepo, clock);
        bookingService = new BookingService(access, reservationRepo, hotelRepo, paymentService, invoiceService, notificationService, auditLog, clock);
        frontDeskService = new FrontDeskService(access, reservationRepo, roomRepo, userRepo, hotelRepo, bookingService, invoiceService, paymentService, auditLog, clock);
        hotelManagementService = new HotelManagementService(access, hotelRepo, roomRepo, userRepo, notificationService, auditLog);
        complaintService = new ComplaintService(access, reservationRepo, userRepo, paymentService, invoiceService, notificationService, auditLog, clock);
        adminService = new AdminService(access, hotelRepo, roomRepo, userRepo, platformSettings, notificationService, auditLog);
        reportService = new ReportService(access, reservationRepo, roomRepo, invoiceService, platformSettings);
        window = new AppWindow(access); accountUI = new AccountUI(accountService, window);                                       // 5
        bookingUI = new BookingUI(bookingService, window); searchUI = new SearchUI(searchService, bookingUI, window);
        reservationUI = new ReservationUI(bookingService, complaintService, bookingUI, window); frontDeskUI = new FrontDeskUI(frontDeskService, window);
        managementUI = new ManagementUI(hotelManagementService, reportService, accountService, window); adminUI = new AdminUI(adminService, complaintService, reportService, accountService, window);
        window.addMenuItem("Home", user -> user != null, accountUI::showHomePage);
        window.addMenuItem("Search hotels", user -> user == null || user.may(Permission.BOOKING), searchUI::showSearchPage);
        window.addMenuItem("My reservations", user -> user != null && user.may(Permission.BOOKING), reservationUI::showMyReservations);
        window.addMenuItem("Front desk", user -> user != null && user.may(Permission.FRONT_DESK), frontDeskUI::showFrontDesk);
        window.addMenuItem("Housekeeping", user -> user != null && user.may(Permission.HOUSEKEEPING), frontDeskUI::showRooms);
        window.addMenuItem("Hotel management", user -> user != null && user.may(Permission.HOTEL_MANAGEMENT), managementUI::showRooms);
        window.addMenuItem("Reports and reviews", user -> user != null && user.may(Permission.HOTEL_MANAGEMENT), managementUI::showReport);
        window.addMenuItem("Complaints", user -> user != null && user.may(Permission.COMPLAINT_HANDLING), adminUI::showComplaints);
        window.addMenuItem("Administration", user -> user != null && user.may(Permission.PLATFORM_ADMINISTRATION), adminUI::showHotels);
        window.addMenuItem("My profile", user -> user != null, accountUI::showProfile);
        window.addMenuItem("Log out", user -> user != null, window::logOut);
        window.addMenuItem("Log in", user -> user == null, accountUI::showLoginPage);
        jobScheduler = new JobScheduler(clock);                                                                           // 6
        jobScheduler.register(new HoldExpiryJob(reservationRepo, auditLog), 1);
        jobScheduler.register(new NoShowJob(reservationRepo, notificationService, auditLog, 23), 15);
        jobScheduler.register(new ReminderJob(reservationRepo, notificationService), 60 * 24);
    }

    public static void main(String[] args) {
        Database db = Database.file(Path.of("stayhub.db"));
        db.initialize(true);
        StayHubApp app = new StayHubApp(db, Clock.systemDefaultZone(), true);
        DemoData.seedUsers(app.userRepo);
        app.jobScheduler.start();
        if (args.length > 0 && args[0].equals("--demo")) { app.demo(); app.jobScheduler.stop(); return; }
        Platform.startup(() -> app.openWindow(new Stage()));
    }

    /** Opens the application window on the login page. Runs on the JavaFX thread. */
    void openWindow(Stage stage) {
        window.open(stage, accountUI::showLoginPage);
        accountUI.showLoginPage();
    }

    /** Console walk-through of the core flow: search, book, pay, concurrent booking, cancel. */
    private void demo() {
        LocalDate in = LocalDate.now().plusDays(10);
        DateRange stay = new DateRange(in, in.plusDays(3));
        User guest = accountService.login("guest@stayhub.test", "Password1");
        System.out.println("Logged in as " + guest.getName());
        List<Hotel> found = searchService.searchHotels(new SearchCriteria("Cairo", stay, 2, null, null, 0, List.of(), "price"));
        found.forEach(h -> System.out.println("Found: " + h.getName() + " (" + h.getStarRating() + " stars)"));
        Hotel hotel = found.get(0);
        long doubleRoom = hotelRepo.findRoomTypes(hotel.getId()).stream().filter(t -> t.getName().equals("Double")).findFirst().orElseThrow().getId();
        Reservation r = bookingService.createReservation(guest.getId(), new BookingRequest(guest.getId(), hotel.getId(), doubleRoom, 1, stay, 2, "WELCOME10", null));
        System.out.println("Held reservation " + r.getId() + " until " + r.getHoldExpiresAt() + ", total " + r.getTotalPrice());
        Invoice inv = bookingService.confirmAndPay(r.getId(), new PaymentDetails("CARD", "4242", "Demo Guest"));
        System.out.println("Confirmed. Invoice total with tax: " + inv.getTotal());
        java.math.BigDecimal refund = bookingService.cancelReservation(r.getId());
        System.out.println("Cancelled. Refund: " + refund);
    }
}
