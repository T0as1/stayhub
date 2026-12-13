package stayhub.ui;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import stayhub.model.*;
import stayhub.service.AccountService;
import stayhub.service.AdminService;
import stayhub.service.ComplaintService;
import stayhub.service.ReportService;

/** Administration of the platform and the complaints of the support agents (Figures 17.11 and 17.12, UC-31 to UC-36, UC-38 and UC-39). */
public class AdminUI {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final Hotel NO_HOTEL = new Hotel(0, "No hotel (platform staff)", "", "", 1, "", HotelStatus.ACTIVE, null);

    private final AdminService adminService;
    private final ComplaintService complaintService;
    private final ReportService reportService;
    private final AccountService accountService;
    private final AppWindow window;

    private HotelStatus shownStatus;                     // the filter of the hotel list, null for all hotels
    private String userText = "";                        // the search text of the users page
    private VBox list;                                   // the table on the left
    private VBox side;                                   // the details or the form on the right
    private Form form;                                   // the form that shows an error, or null
    private Label message;                               // shows the message of every other action

    public AdminUI(AdminService adminService, ComplaintService complaintService, ReportService reportService, AccountService accountService, AppWindow window) {
        this.adminService = adminService; this.complaintService = complaintService; this.reportService = reportService; this.accountService = accountService; this.window = window;
    }

    private long userId() { return window.getUser().getId(); }

    private void attempt(Runnable action) {
        Form.hide(message);
        try { action.run(); }
        catch (RuntimeException exception) { showMessage(AppWindow.messageOf(exception)); }
    }

    /** Runs a change, shows the page with the new data again and confirms the change. */
    private void change(Runnable action, Runnable page, String notice) {
        attempt(() -> {
            action.run();
            page.run();
            Form.show(message, notice, "notice");
        });
    }

    /** Shows why an action was refused, in the form that was submitted or above the lists. */
    public void showMessage(String text) { if (form != null) form.showError("", text); else Form.show(message, text, "error"); }

    // ---------------------------------------------------------------- page parts
    private void newPage() {
        form = null;
        message = Ui.label("");
        Form.hide(message);
        list = new VBox(10);
        list.getStyleClass().add("main");
        side = new VBox(16);
        side.getStyleClass().add("side");
    }

    private void showAdminPage(Node... content) {
        FlowPane sections = new FlowPane(10, 8, Ui.button("Hotels", this::showHotels), Ui.button("Users", this::showUsers), Ui.button("Reviews", this::showReviews),
                Ui.button("Tax and commission", this::showSettings), Ui.button("Platform report", this::showReport), Ui.button("Audit log", this::showAuditLog));
        sections.setAlignment(Pos.CENTER);
        VBox page = Ui.page("Administration", sections, message);
        page.getChildren().addAll(content);
        window.show(page);
    }

    private Form newForm(String title) { return new Form(title, submitted -> form = submitted); }

    /** An action outside a form: its message is shown above the lists. */
    private Button action(String text, Runnable action) { return Ui.button(text, () -> { form = null; action.run(); }); }

    private static FlowPane bar(Node... parts) {
        FlowPane bar = new FlowPane(10, 8, parts);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    // ---------------------------------------------------------------- UC-31: hotels
    public void showHotels() {
        newPage();
        List<String> names = new ArrayList<>(List.of("All hotels"));
        for (HotelStatus status : HotelStatus.values()) names.add(Ui.text(status));
        ComboBox<String> filter = Ui.choice(names, name -> name);
        filter.setAccessibleText("Status of the hotels");
        filter.getSelectionModel().select(shownStatus == null ? 0 : shownStatus.ordinal() + 1);
        filter.setOnAction(event -> {
            int chosen = filter.getSelectionModel().getSelectedIndex();
            shownStatus = chosen <= 0 ? null : HotelStatus.values()[chosen - 1];
            showHotels();
        });
        VBox left = new VBox(10, bar(Ui.title("Hotels"), filter), list);
        showAdminPage(Ui.row(left, side));
        showList(adminService.findHotels(shownStatus));
        side.getChildren().setAll(hotelForm());
    }

    public void showList(List<Hotel> hotels) {
        list.getChildren().setAll(Ui.table(hotels, "No hotels with this status", 420, this::showHotel,
                Ui.column("Name", 220, Hotel::getName), Ui.column("City", 130, Hotel::getCity), Ui.column("Stars", 90, hotel -> Ui.stars(hotel.getStarRating())), Ui.column("Status", 130, hotel -> Ui.text(hotel.getStatus()))));
    }

    private Form hotelForm() {
        Form input = newForm("New hotel");
        TextField name = input.add("name", "Name", new TextField()), city = input.add("city", "City", new TextField()), address = input.add("address", "Address", new TextField());
        ComboBox<Integer> stars = input.add("stars", "Stars", Ui.choice(List.of(3, 1, 2, 4, 5), String::valueOf));
        TextField description = input.add("description", "Description", new TextField());
        input.addSubmit("Create hotel", () -> attempt(() -> {
            Hotel created = adminService.createHotel(userId(), new Hotel(0, name.getText(), city.getText(), address.getText(), stars.getValue(), description.getText(), HotelStatus.PENDING, null));
            shownStatus = null;
            showHotels();
            showHotel(created);
            Form.show(message, created.getName() + " is created. Add its first manager now.", "notice");
        }));
        return input;
    }

    private void showHotel(Hotel hotel) {
        List<User> managers = accountService.findStaff(hotel.getId()).stream().filter(user -> user.getRole() == Role.MANAGER).toList();
        VBox card = Ui.card(hotel.getName(), Ui.label(Ui.text(hotel.getStatus()), "status"), Ui.label(Ui.stars(hotel.getStarRating()) + "  " + hotel.getCity()), Ui.label(hotel.getAddress() == null ? "" : hotel.getAddress(), "hint"),
                Ui.label(managers.isEmpty() ? "This hotel has no manager yet." : "Manager: " + managers.stream().map(user -> user.getName() + " (" + user.getEmail() + ")").collect(Collectors.joining(", "))));
        TextField reason = new TextField();
        long id = hotel.getId();
        FlowPane actions = new FlowPane(8, 8);
        switch (hotel.getStatus()) {
            case PENDING:   actions.getChildren().addAll(action("Approve", () -> approve(id)), action("Reject", () -> reject(id, reason.getText()))); break;
            case ACTIVE:    actions.getChildren().addAll(action("Suspend", () -> suspend(id, reason.getText())), action("Close hotel", () -> close(id))); break;
            case SUSPENDED: actions.getChildren().addAll(action("Reinstate", () -> reinstate(id)), action("Close hotel", () -> close(id))); break;
            default:        card.getChildren().add(Ui.label("This status is final.", "hint"));
        }
        if (hotel.getStatus() == HotelStatus.PENDING || hotel.getStatus() == HotelStatus.ACTIVE) {
            Label caption = new Label("Reason (needed to " + (hotel.getStatus() == HotelStatus.PENDING ? "reject)" : "suspend)"));
            caption.setLabelFor(reason);
            card.getChildren().addAll(caption, reason);
        }
        card.getChildren().add(actions);
        side.getChildren().setAll(card);
        if (managers.isEmpty() && (hotel.getStatus() == HotelStatus.PENDING || hotel.getStatus() == HotelStatus.ACTIVE)) side.getChildren().add(managerForm(hotel));
        side.getChildren().add(Ui.button("New hotel", this::showHotels));
    }

    private Form managerForm(Hotel hotel) {
        Form input = newForm("First manager of " + hotel.getName());
        TextField name = input.add("name", "Name", new TextField()), email = input.add("email", "Email", new TextField()), phone = input.add("phone", "Phone", new TextField());
        PasswordField password = input.add("password", "First password (8 characters, a letter and a digit)", new PasswordField());
        input.addSubmit("Create manager", () -> change(() -> accountService.createStaff(userId(), new RegistrationForm(name.getText(), email.getText(), phone.getText(), password.getText()), Role.MANAGER, hotel.getId()),
                () -> { showHotels(); showHotel(hotel); }, "The manager can log in and set up the rooms of the hotel."));
        return input;
    }

    public void approve(long hotelId) { change(() -> adminService.approveHotel(userId(), hotelId), this::showHotels, "The hotel is approved and guests can find it."); }
    public void reject(long hotelId, String reason) { change(() -> adminService.rejectHotel(userId(), hotelId, reason), this::showHotels, "The hotel is rejected."); }
    public void suspend(long hotelId, String reason) { change(() -> adminService.suspendHotel(userId(), hotelId, reason), this::showHotels, "The hotel is suspended. Its reservations stay valid."); }
    public void reinstate(long hotelId) { change(() -> adminService.reinstateHotel(userId(), hotelId), this::showHotels, "The hotel is open for booking again."); }
    public void close(long hotelId) { change(() -> adminService.closeHotel(userId(), hotelId), this::showHotels, "The hotel is closed."); }

    // ---------------------------------------------------------------- UC-32: users
    public void showUsers() {
        newPage();
        Map<Long, String> hotels = hotelNames();
        TextField search = new TextField(userText);
        search.setPromptText("Name, email or role");
        search.setAccessibleText("Find users");
        Runnable find = () -> { userText = search.getText(); showUsers(); };
        search.setOnAction(event -> find.run());
        list.getChildren().setAll(bar(Ui.title("Users"), search, Ui.button("Find", find)), Ui.table(accountService.findUsers(userText), "No user matches", 420, this::showUser,
                Ui.column("Name", 160, User::getName), Ui.column("Email", 190, User::getEmail), Ui.column("Role", 100, user -> Ui.text(user.getRole())),
                Ui.column("Hotel", 110, user -> user instanceof HotelStaff ? hotels.get(((HotelStaff) user).getHotelId()) : ""), Ui.column("Status", 70, user -> Ui.state(user.isActive()))));
        side.getChildren().setAll(userForm());
        showAdminPage(Ui.row(list, side));
    }

    private Map<Long, String> hotelNames() { return adminService.findHotels(null).stream().collect(Collectors.toMap(Hotel::getId, Hotel::getName)); }

    private Form userForm() {
        Form input = newForm("New staff account");
        TextField name = input.add("name", "Name", new TextField()), email = input.add("email", "Email", new TextField()), phone = input.add("phone", "Phone", new TextField());
        PasswordField password = input.add("password", "First password (8 characters, a letter and a digit)", new PasswordField());
        ComboBox<Role> role = input.add("role", "Role", Ui.choice(Arrays.stream(Role.values()).filter(r -> r != Role.GUEST).toList(), Ui::text));
        List<Hotel> hotels = new ArrayList<>(List.of(NO_HOTEL));
        hotels.addAll(adminService.findHotels(null));
        ComboBox<Hotel> hotel = input.add("hotel", "Hotel (for hotel staff)", Ui.choice(hotels, Hotel::getName));
        input.addSubmit("Create account", () -> saveUser(new RegistrationForm(name.getText(), email.getText(), phone.getText(), password.getText()), role.getValue(), hotel.getValue().getId()));
        return input;
    }

    public void saveUser(RegistrationForm account, Role role, long hotelId) {
        change(() -> accountService.createStaff(userId(), account, role, hotelId), this::showUsers, "The account is created.");
    }

    private void showUser(User user) {
        VBox card = Ui.card(user.getName(), Ui.label(Ui.text(user.getRole()) + ", " + (user.isActive() ? "active" : "inactive"), "status"), Ui.label(user.getEmail(), "hint"), Ui.label(user.getPhone() == null ? "" : user.getPhone(), "hint"));
        if (user.getId() == userId()) card.getChildren().add(Ui.label("This is your own account.", "hint"));
        else card.getChildren().add(new FlowPane(8, 8, action(user.isActive() ? "Deactivate account" : "Activate account", () -> setActive(user.getId(), !user.isActive())),
                action("Send password reset", () -> change(() -> accountService.resetPassword(user.getEmail()), this::showUsers, "A reset link was sent to " + user.getEmail() + "."))));
        side.getChildren().setAll(card, Ui.button("New staff account", this::showUsers));
    }

    public void setActive(long accountId, boolean active) {
        change(() -> accountService.setActive(userId(), accountId, active), this::showUsers, active ? "The account is active again." : "The account is deactivated.");
    }

    // ---------------------------------------------------------------- UC-33: reviews
    private void showReviews() {
        newPage();
        Map<Long, String> hotels = hotelNames();
        list.getChildren().setAll(Ui.title("Reviews, newest first"), Ui.table(adminService.findReviews(), "No reviews yet", 420, review -> showReview(review, hotels.get(review.getHotelId())),
                Ui.column("Hotel", 160, review -> hotels.get(review.getHotelId())), Ui.column("Rating", 90, review -> Ui.stars(review.getRating())),
                Ui.column("Comment", 290, review -> review.getComment() == null ? "" : review.getComment()), Ui.column("Shown", 70, review -> review.isHidden() ? "Hidden" : "Yes")));
        side.getChildren().setAll(Ui.card("Select a review", Ui.label("A hidden review is not deleted. It does not count in the rating of the hotel.", "hint")));
        showAdminPage(Ui.row(list, side));
    }

    private void showReview(Review review, String hotel) {
        Form input = newForm((review.isHidden() ? "Hidden review of " : "Review of ") + hotel);
        input.getChildren().addAll(Ui.label(Ui.stars(review.getRating())), Ui.label(review.getComment() == null ? "" : review.getComment()));
        if (review.getManagerReply() != null) input.getChildren().add(Ui.label("Reply of the hotel: " + review.getManagerReply(), "hint"));
        TextField reason = input.add("reason", review.isHidden() ? "Reason" : "Reason for hiding", new TextField());
        input.addSubmit(review.isHidden() ? "Show review again" : "Hide review", () -> setReviewHidden(review.getId(), !review.isHidden(), reason.getText()));
        side.getChildren().setAll(input);
    }

    public void setReviewHidden(long reviewId, boolean hidden, String reason) {
        change(() -> adminService.setReviewHidden(userId(), reviewId, hidden, reason), this::showReviews, hidden ? "The review is hidden." : "The review is shown again.");
    }

    // ---------------------------------------------------------------- UC-34: tax and commission
    private void showSettings() {
        newPage();
        PlatformSettings settings = adminService.getSettings();
        Form input = newForm("Tax and commission");
        input.getChildren().add(Ui.label("New rates count for new invoices. An invoice that was closed at check-out keeps its rate.", "hint"));
        TextField tax = input.add("tax", "Tax rate in percent", new TextField(settings.getTaxRate().toPlainString()));
        TextField commission = input.add("commission", "Commission of the platform in percent", new TextField(settings.getCommissionRate().toPlainString()));
        input.addSubmit("Save rates", () -> saveSettings(tax.getText(), commission.getText()));
        showAdminPage(Ui.row(input));
    }

    public void saveSettings(String taxRate, String commissionRate) {
        change(() -> adminService.updateSettings(userId(), rate(taxRate), rate(commissionRate)), this::showSettings, "The rates are saved.");
    }

    /** The service refuses null, so a text that is no number gets the same message as a number outside 0 to 100. */
    private static BigDecimal rate(String text) { return text.trim().matches("-?\\d{1,3}(\\.\\d{1,2})?") ? new BigDecimal(text.trim()) : null; }

    // ---------------------------------------------------------------- UC-35: platform report
    /** The report of this month. */
    public void showReport() {
        LocalDate today = LocalDate.now();
        showReport(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()));
    }

    private void showReport(LocalDate first, LocalDate last) {
        DateRange period = Ui.period(first, last);
        Report report = reportService.platformReport(period);
        newPage();
        DatePicker start = new DatePicker(first), end = new DatePicker(last);
        start.setAccessibleText("First day"); end.setAccessibleText("Last day");
        Button show = action("Show report", () -> attempt(() -> showReport(start.getValue(), end.getValue())));
        show.getStyleClass().add("primary");
        FlowPane dates = bar(new Label("From"), start, new Label("to"), end, show,
                action("Export as CSV", () -> attempt(() -> { String notice = Ui.exportReport(report, message.getScene().getWindow()); if (notice != null) Form.show(message, notice, "notice"); })));
        dates.setAlignment(Pos.CENTER);

        Map<String, Report> byHotel = new LinkedHashMap<>();
        for (Hotel hotel : adminService.findHotels(null)) if (hotel.getStatus() != HotelStatus.PENDING && hotel.getStatus() != HotelStatus.REJECTED) byHotel.put(hotel.getName(), reportService.hotelReport(hotel.getId(), period));
        Map<String, Double> occupancy = new LinkedHashMap<>();
        byHotel.forEach((name, figures) -> occupancy.put(name, figures.occupancyRate() * 100));
        TableView<Map.Entry<String, Report>> table = Ui.table(List.copyOf(byHotel.entrySet()), "No hotels", 220, row -> { },
                Ui.column("Hotel", 170, row -> row.getKey()), Ui.column("Revenue", 130, row -> Ui.money(row.getValue().revenue())), Ui.column("Commission", 120, row -> Ui.money(row.getValue().commission())),
                Ui.column("Arrivals", 80, row -> String.valueOf(row.getValue().reservationCount())), Ui.column("Cancelled", 80, row -> Ui.percent(row.getValue().cancellationRate())));
        showAdminPage(dates, Ui.figures(report), Ui.row(new VBox(10, Ui.title("By hotel"), table), Ui.bars("Occupancy by hotel", occupancy, 100, value -> Ui.percent(value / 100))));
    }

    // ---------------------------------------------------------------- UC-36: audit log
    public void showAuditLog() { showAuditLog("", null, null); }

    private void showAuditLog(String text, LocalDate first, LocalDate last) {
        newPage();
        Map<Long, String> names = accountService.findUsers("").stream().collect(Collectors.toMap(User::getId, User::getName));
        TextField search = new TextField(text);
        search.setPromptText("User, action or entity");
        search.setAccessibleText("Filter by user, action or entity");
        DatePicker start = new DatePicker(first), end = new DatePicker(last);
        start.setAccessibleText("First day"); end.setAccessibleText("Last day");
        Runnable find = () -> showAuditLog(search.getText(), start.getValue(), end.getValue());
        search.setOnAction(event -> find.run());
        FlowPane filters = bar(search, new Label("From"), start, new Label("to"), end, Ui.button("Show entries", find));
        filters.setAlignment(Pos.CENTER);
        TableView<AuditLogEntry> table = Ui.table(adminService.findAuditEntries(text, first, last), "No matching entries", 440, entry -> { },
                Ui.column("Time", 160, entry -> TIME.format(entry.getAt())), Ui.column("User", 180, entry -> names.getOrDefault(entry.getUserId(), "System")),
                Ui.column("Action", 500, AuditLogEntry::getAction), Ui.column("Entity", 160, entry -> entry.getEntityRef() == null ? "" : entry.getEntityRef()));
        table.setPrefWidth(1040);
        table.setMaxWidth(1040);
        showAdminPage(filters, table);
    }

    // ---------------------------------------------------------------- UC-38 and UC-39: complaints
    /** The complaints of the logged-in support agent. */
    public void showComplaints() {
        newPage();
        TableView<Complaint> table = Ui.table(complaintService.findAssigned(userId()), "You have no open complaints", 460, complaint -> { form = null; openComplaint(complaint.getId()); },
                Ui.column("No.", 60, complaint -> String.valueOf(complaint.getId())), Ui.column("Sent", 160, complaint -> TIME.format(complaint.getCreatedAt())), Ui.column("Guest", 190, complaint -> complaintService.findGuest(complaint).getName()),
                Ui.column("Status", 130, complaint -> Ui.text(complaint.getStatus())), Ui.column("Complaint", 480, Complaint::getText));
        table.setPrefWidth(1040);
        table.setMaxWidth(1040);
        window.show(Ui.page("My complaints", message, Ui.label("Select a complaint to open it.", "hint"), table));
    }

    public void openComplaint(long complaintId) { attempt(() -> showComplaint(complaintService.openComplaint(userId(), complaintId))); }

    /** The complaint with its reservation and payments, and the actions that its status allows. */
    public void showComplaint(Complaint complaint) {
        newPage();
        Reservation reservation = complaintService.findReservation(complaint);
        User guest = complaintService.findGuest(complaint);
        VBox text = Ui.card("Complaint " + complaint.getId(), Ui.label(Ui.text(complaint.getStatus()), "status"), Ui.label(complaint.getText()),
                Ui.label("Sent on " + TIME.format(complaint.getCreatedAt()) + " by " + guest.getName() + ", " + guest.getEmail(), "hint"));
        if (complaint.getResolution() != null) text.getChildren().addAll(Ui.label("Reply", "caption"), Ui.label(complaint.getResolution()));
        VBox stay = Ui.card("Reservation " + reservation.getId(), Ui.label(Ui.text(reservation.getStatus()), "status"), Ui.label(Ui.stay(reservation.getRange())),
                Ui.label(Ui.count(reservation.getRooms().size(), "room") + ", " + Ui.count(reservation.getGuestCount(), "guest") + ", room price " + Ui.money(reservation.getTotalPrice())));
        TableView<Payment> payments = Ui.table(complaintService.findPayments(complaint.getId()), "No payments", 150, payment -> { },
                Ui.column("Time", 170, payment -> payment.getPaidAt() == null ? "" : TIME.format(payment.getPaidAt())), Ui.column("Type", 120, payment -> Ui.text(payment.getType())),
                Ui.column("Amount", 160, payment -> Ui.money(payment.getAmount())), Ui.column("Status", 130, payment -> Ui.text(payment.getStatus())));
        list.getChildren().setAll(text, stay, Ui.title("Payments"), payments);

        if (complaint.getStatus() == ComplaintStatus.IN_REVIEW) side.getChildren().setAll(replyForm(complaint), refundForm(complaint));
        else if (complaint.getStatus() == ComplaintStatus.REFUND_PROCESSING) side.getChildren().setAll(replyForm(complaint));
        else if (complaint.getStatus() == ComplaintStatus.RESOLVED) side.getChildren().setAll(Ui.card("Answered", Ui.label("The guest can close the complaint. Close it yourself if the guest does not react for 7 days.", "hint"),
                action("Close complaint", () -> change(() -> complaintService.close(userId(), complaint.getId()), this::showComplaints, "Complaint " + complaint.getId() + " is closed."))));
        window.show(Ui.page("Complaint", Ui.button("Back to my complaints", this::showComplaints), message, Ui.row(list, side)));
    }

    private static TextArea area() {
        TextArea area = new TextArea();
        area.setPrefRowCount(4);
        area.setWrapText(true);
        return area;
    }

    private Form replyForm(Complaint complaint) {
        Form input = newForm("Reply without a refund");
        TextArea reply = input.add("reply", "Reply to the guest", area());
        input.addSubmit("Send reply", () -> resolve(complaint.getId(), reply.getText()));
        return input;
    }

    private Form refundForm(Complaint complaint) {
        Form input = newForm("Refund and reply");
        input.getChildren().add(Ui.label("At most " + Ui.money(complaintService.findRefundable(complaint.getId())) + " can be refunded.", "hint"));
        TextField amount = input.add("amount", "Amount", new TextField());
        TextArea note = input.add("note", "Note (the guest receives it as the reply)", area());
        input.addSubmit("Issue refund", () -> attempt(() -> issueRefund(complaint.getId(), Ui.price(amount), note.getText())));
        return input;
    }

    public void issueRefund(long complaintId, BigDecimal amount, String note) {
        attempt(() -> {
            Payment refund = complaintService.issueRefund(userId(), complaintId, amount, note);
            openComplaint(complaintId);
            if (refund.getStatus() == PaymentStatus.APPROVED) Form.show(message, Ui.money(refund.getAmount()) + " was refunded and the guest is notified.", "notice");
            else showMessage("The refund failed. The complaint is in review again, please try later.");
        });
    }

    public void resolve(long complaintId, String reply) {
        change(() -> complaintService.resolve(userId(), complaintId, reply), () -> openComplaint(complaintId), "The reply is saved and the guest is notified.");
    }
}
