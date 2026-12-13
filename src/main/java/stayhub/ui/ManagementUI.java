package stayhub.ui;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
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
import stayhub.service.HotelManagementService;
import stayhub.service.ReportService;

/** Configuration, staff, reports and reviews of one hotel (Figures 17.9 and 17.10, UC-24 to UC-30). */
public class ManagementUI {
    private final HotelManagementService managementService;
    private final ReportService reportService;
    private final AccountService accountService;
    private final AppWindow window;

    private RoomType roomType;                           // the room type whose seasons are shown
    private LocalDate from;                              // the period of the report, both days included
    private LocalDate to;
    private VBox side;                                   // the forms beside the lists
    private Form form;                                   // the form that shows an error, or null
    private Label message;                               // shows the message of every other action

    public ManagementUI(HotelManagementService managementService, ReportService reportService, AccountService accountService, AppWindow window) {
        this.managementService = managementService; this.reportService = reportService; this.accountService = accountService; this.window = window;
    }

    private long managerId() { return window.getUser().getId(); }
    private long hotelId() { return ((HotelStaff) window.getUser()).getHotelId(); }

    private void newPage() {
        form = null;
        message = Ui.label("");
        Form.hide(message);
    }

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
    /** One page of the hotel management: the lists on the left, the forms on the right. */
    private void showPage(Node[] lists, Node... forms) {
        newPage();
        FlowPane sections = new FlowPane(10, 8, Ui.button("Rooms", this::showRooms), Ui.button("Seasonal rates", this::showSeasons), Ui.button("Maintenance", this::showIssues),
                Ui.button("Extra services", this::showServices), Ui.button("Promotions", this::showPromotions), Ui.button("Cancellation policy", this::showPolicy), Ui.button("Staff", this::showStaff));
        sections.setAlignment(Pos.CENTER);
        VBox left = new VBox(10, lists);
        left.getStyleClass().add("main");
        side = new VBox(16, forms);
        side.getStyleClass().add("side");
        HBox row = Ui.row(left);
        if (forms.length > 0) row.getChildren().add(side);
        window.show(Ui.page("Hotel management", sections, message, row));
    }

    private Form newForm(String title) { return new Form(title, submitted -> form = submitted); }

    private static CheckBox checkBox(String text, boolean selected) {
        CheckBox box = new CheckBox(text);
        box.setSelected(selected);
        return box;
    }

    private static int number(TextField field, String caption) {
        String text = field.getText().trim();
        if (!text.matches("-?\\d{1,6}")) throw new IllegalArgumentException(caption + " must be a whole number");
        return Integer.parseInt(text);
    }

    // ---------------------------------------------------------------- UC-24: room types and rooms
    public void showRooms() {
        List<RoomType> types = managementService.findRoomTypes(hotelId());
        Map<Long, String> names = types.stream().collect(Collectors.toMap(RoomType::getId, RoomType::getName));
        VBox typeForm = new VBox(10), roomForm = new VBox(10);
        Runnable newType = () -> typeForm.getChildren().setAll(roomTypeForm(null)), newRoom = () -> roomForm.getChildren().setAll(roomForm(null, types));
        newType.run(); newRoom.run();
        TableView<RoomType> typeTable = Ui.table(types, "No room types yet", 190, type -> typeForm.getChildren().setAll(roomTypeForm(type), Ui.button("New room type", newType)),
                Ui.column("Name", 260, RoomType::getName), Ui.column("Guests", 120, type -> String.valueOf(type.getCapacity())), Ui.column("Base price", 200, type -> Ui.money(type.getBasePrice())));
        TableView<Room> roomTable = Ui.table(managementService.findRooms(hotelId()), "No rooms yet", 330, room -> roomForm.getChildren().setAll(roomForm(room, types), Ui.button("New room", newRoom)),
                Ui.column("Number", 110, Room::getNumber), Ui.column("Floor", 80, room -> String.valueOf(room.getFloor())), Ui.column("Type", 170, room -> names.get(room.getRoomTypeId())),
                Ui.column("Status", 140, room -> room.isOccupied() ? "Guest staying" : Ui.text(room.getCleaningStatus())), Ui.column("In use", 90, room -> room.isActive() ? "Yes" : "No"));
        showPage(new Node[] { Ui.title("Room types"), typeTable, Ui.title("Rooms"), roomTable }, typeForm, roomForm);
    }

    private Form roomTypeForm(RoomType selected) {
        Form input = newForm(selected == null ? "New room type" : "Change " + selected.getName());
        TextField name = input.add("name", "Name of the type", new TextField(selected == null ? "" : selected.getName()));
        TextField capacity = input.add("capacity", "Guests per room", new TextField(selected == null ? "2" : String.valueOf(selected.getCapacity())));
        TextField price = input.add("price", "Base price per night", new TextField(selected == null ? "" : selected.getBasePrice().toPlainString()));
        input.addSubmit("Save room type", () -> attempt(() ->
                saveRoomType(new RoomType(selected == null ? 0 : selected.getId(), hotelId(), name.getText(), number(capacity, "The number of guests"), Ui.price(price)))));
        return input;
    }

    public void saveRoomType(RoomType type) { change(() -> managementService.saveRoomType(managerId(), type), this::showRooms, "The room type is saved."); }

    private Form roomForm(Room selected, List<RoomType> types) {
        Form input = newForm(selected == null ? "New room" : "Change room " + selected.getNumber());
        TextField number = input.add("number", "Room number", new TextField(selected == null ? "" : selected.getNumber()));
        TextField floor = input.add("floor", "Floor", new TextField(selected == null ? "1" : String.valueOf(selected.getFloor())));
        ComboBox<RoomType> type = input.add("type", "Type of the room", Ui.choice(types, RoomType::getName));
        CheckBox inUse = checkBox("The room is in use", selected == null || selected.isActive());
        if (selected != null) {
            types.stream().filter(t -> t.getId() == selected.getRoomTypeId()).findFirst().ifPresent(type.getSelectionModel()::select);
            type.setDisable(true);                       // the type of an existing room cannot change
            input.getChildren().add(inUse);
        }
        input.addSubmit("Save room", () -> attempt(() -> {
            long typeId = type.getValue() == null ? 0 : type.getValue().getId();
            int level = number(floor, "The floor");
            saveRoom(selected == null ? new Room(0, hotelId(), typeId, number.getText(), level, CleaningStatus.CLEAN, false, true)
                    : new Room(selected.getId(), hotelId(), typeId, number.getText(), level, selected.getCleaningStatus(), selected.isOccupied(), inUse.isSelected()));
        }));
        return input;
    }

    public void saveRoom(Room room) { change(() -> managementService.saveRoom(managerId(), room), this::showRooms, "Room " + room.getNumber().trim() + " is saved."); }

    // ---------------------------------------------------------------- UC-24: seasonal rates
    private void showSeasons() {
        List<RoomType> types = managementService.findRoomTypes(hotelId());
        long shown = roomType == null ? 0 : roomType.getId();
        roomType = types.stream().filter(type -> type.getId() == shown).findFirst().orElse(types.isEmpty() ? null : types.get(0));
        if (roomType == null) { showPage(new Node[] { Ui.label("Add a room type first.") }); return; }
        ComboBox<RoomType> choice = Ui.choice(types, type -> type.getName() + ", base price " + Ui.money(type.getBasePrice()));
        choice.setAccessibleText("Room type");
        choice.getSelectionModel().select(roomType);
        choice.setOnAction(event -> { roomType = choice.getValue(); showSeasons(); });

        Form input = newForm("Set a seasonal rate");
        input.getChildren().add(Ui.label("The rate of the check-in day counts for the whole stay. The same days again get the new price.", "hint"));
        DatePicker first = input.add("from", "First day", new DatePicker()), last = input.add("to", "Last day", new DatePicker());
        TextField price = input.add("price", "Price per night", new TextField());
        long typeId = roomType.getId();
        input.addSubmit("Save rate", () -> attempt(() -> setSeasonalRate(typeId, Ui.period(first.getValue(), last.getValue()), Ui.price(price))));

        TableView<Map.Entry<DateRange, BigDecimal>> seasons = Ui.table(List.copyOf(managementService.findSeasonalRates(typeId).entrySet()), "The base price counts all year", 300, season -> {
            first.setValue(season.getKey().checkIn()); last.setValue(season.getKey().checkOut().minusDays(1)); price.setText(season.getValue().toPlainString());
        }, Ui.column("First day", 200, season -> Ui.date(season.getKey().checkIn())), Ui.column("Last day", 200, season -> Ui.date(season.getKey().checkOut().minusDays(1))), Ui.column("Price per night", 200, season -> Ui.money(season.getValue())));
        showPage(new Node[] { Ui.title("Seasonal rates"), choice, seasons }, input);
    }

    public void setSeasonalRate(long roomTypeId, DateRange season, BigDecimal price) {
        change(() -> managementService.setSeasonalRate(managerId(), roomTypeId, season, price), this::showSeasons, "The seasonal rate is saved.");
    }

    // ---------------------------------------------------------------- UC-24: maintenance issues
    private void showIssues() {
        Map<Long, String> rooms = managementService.findRooms(hotelId()).stream().collect(Collectors.toMap(Room::getId, Room::getNumber));
        List<MaintenanceIssue> issues = managementService.findOpenIssues(hotelId());
        VBox list = Ui.card("Open maintenance issues");
        list.getStyleClass().add("main");
        if (issues.isEmpty()) list.getChildren().add(Ui.label("There are no open issues.", "hint"));
        for (MaintenanceIssue issue : issues) {
            String number = rooms.get(issue.getRoomId());
            Button close = Ui.button("Close issue", () -> closeIssue(issue.getId()));
            close.setAccessibleText("Close issue of room " + number);
            VBox line = new VBox(6, Ui.label("Room " + number, "caption"), Ui.label(issue.getDescription()), Ui.label("Reported on " + Ui.date(issue.getReportedAt().toLocalDate()), "hint"), close);
            line.getStyleClass().add("line");
            list.getChildren().add(line);
        }
        showPage(new Node[] { list });
    }

    public void closeIssue(long issueId) {
        form = null;
        change(() -> managementService.closeIssue(managerId(), issueId), this::showIssues, "The issue is closed. Housekeeping can clean the room now.");
    }

    // ---------------------------------------------------------------- UC-25: extra services
    private void showServices() {
        TableView<ExtraService> services = Ui.table(managementService.findServices(hotelId()), "No extra services yet", 380, service -> side.getChildren().setAll(serviceForm(service), Ui.button("New service", this::showServices)),
                Ui.column("Name", 280, ExtraService::getName), Ui.column("Price", 180, service -> Ui.money(service.getPrice())), Ui.column("Status", 140, service -> Ui.state(service.isActive())));
        showPage(new Node[] { Ui.title("Extra services"), services }, serviceForm(null));
    }

    private Form serviceForm(ExtraService selected) {
        Form input = newForm(selected == null ? "New service" : "Change " + selected.getName());
        TextField name = input.add("name", "Name of the service", new TextField(selected == null ? "" : selected.getName()));
        TextField price = input.add("price", "Price", new TextField(selected == null ? "" : selected.getPrice().toPlainString()));
        CheckBox active = checkBox("The front desk can sell it", selected == null || selected.isActive());
        input.getChildren().add(active);
        input.addSubmit("Save service", () -> attempt(() -> saveService(new ExtraService(selected == null ? 0 : selected.getId(), hotelId(), name.getText(), Ui.price(price), active.isSelected()))));
        return input;
    }

    public void saveService(ExtraService service) { change(() -> managementService.saveService(managerId(), service), this::showServices, "The service is saved."); }

    // ---------------------------------------------------------------- UC-26: promotions
    private void showPromotions() {
        TableView<Promotion> promotions = Ui.table(managementService.findPromotions(hotelId()), "No promotions yet", 380, promotion -> side.getChildren().setAll(promotionForm(promotion), Ui.button("New promotion", this::showPromotions)),
                Ui.column("Code", 160, Promotion::getCode), Ui.column("Discount", 90, promotion -> promotion.getDiscountPercent() + " %"), Ui.column("First day", 130, promotion -> Ui.date(promotion.getValidFrom())),
                Ui.column("Last day", 130, promotion -> Ui.date(promotion.getValidTo())), Ui.column("Status", 100, promotion -> Ui.state(promotion.isActive())));
        showPage(new Node[] { Ui.title("Promotions"), promotions }, promotionForm(null));
    }

    private Form promotionForm(Promotion selected) {
        Form input = newForm(selected == null ? "New promotion" : "Change " + selected.getCode());
        TextField code = input.add("code", "Code", new TextField(selected == null ? "" : selected.getCode()));
        code.setDisable(selected != null);               // guests already know the code
        TextField discount = input.add("discount", "Discount in percent", new TextField(selected == null ? "" : String.valueOf(selected.getDiscountPercent())));
        DatePicker first = input.add("from", "First day", new DatePicker(selected == null ? null : selected.getValidFrom()));
        DatePicker last = input.add("to", "Last day", new DatePicker(selected == null ? null : selected.getValidTo()));
        CheckBox active = checkBox("Guests can use the code", selected == null || selected.isActive());
        input.getChildren().add(active);
        input.addSubmit("Save promotion", () -> attempt(() ->
                savePromotion(new Promotion(selected == null ? 0 : selected.getId(), hotelId(), code.getText().trim(), number(discount, "The discount"), first.getValue(), last.getValue(), active.isSelected()))));
        return input;
    }

    public void savePromotion(Promotion promotion) { change(() -> managementService.savePromotion(managerId(), promotion), this::showPromotions, "The promotion is saved."); }

    // ---------------------------------------------------------------- UC-27: cancellation policy
    private void showPolicy() {
        CancellationPolicy current = managementService.findHotel(hotelId()).getPolicy();
        Form input = newForm("Cancellation policy");
        input.getStyleClass().add("main");
        input.getChildren().addAll(Ui.label("Now: " + Ui.policy(current)), Ui.label("A new policy counts only for new reservations.", "hint"));
        ComboBox<String> type = input.add("type", "Policy", Ui.choice(List.of("FLEXIBLE", "MODERATE", "STRICT", "NON_REFUNDABLE"), t -> t.equals("NON_REFUNDABLE") ? "Non-refundable" : t.charAt(0) + t.substring(1).toLowerCase(Locale.ENGLISH)));
        TextField hours = input.add("hours", "Free cancellation until this many hours before check-in", new TextField());
        TextField penalty = input.add("penalty", "Percent that the hotel keeps after that", new TextField());
        Consumer<CancellationPolicy> fill = policy -> {
            hours.setText(String.valueOf(policy.getFreeCancellationHours()));
            penalty.setText(policy.getPenaltyPercent().stripTrailingZeros().toPlainString());
            boolean fixed = policy.type().equals("NON_REFUNDABLE");
            hours.setDisable(fixed); penalty.setDisable(fixed);
        };
        type.getSelectionModel().select(current.type());
        fill.accept(current);
        type.setOnAction(event -> fill.accept(type.getValue().equals("STRICT") ? new StrictPolicy() : type.getValue().equals("FLEXIBLE") ? new FlexiblePolicy() : type.getValue().equals("MODERATE") ? new ModeratePolicy() : new NonRefundablePolicy()));
        input.addSubmit("Save policy", () -> attempt(() -> savePolicy(CancellationPolicy.of(type.getValue(), number(hours, "The hours"), number(penalty, "The percentage")))));
        showPage(new Node[] { input });
    }

    public void savePolicy(CancellationPolicy policy) { change(() -> managementService.setPolicy(managerId(), policy), this::showPolicy, "The policy is saved."); }

    // ---------------------------------------------------------------- UC-28: staff accounts
    public void showStaff() {
        TableView<User> staff = Ui.table(accountService.findStaff(hotelId()), "No staff yet", 380, this::showMember,
                Ui.column("Name", 190, User::getName), Ui.column("Email", 220, User::getEmail), Ui.column("Role", 120, user -> Ui.text(user.getRole())), Ui.column("Status", 90, user -> Ui.state(user.isActive())));
        showPage(new Node[] { Ui.title("Staff of the hotel"), staff }, staffForm());
    }

    private Form staffForm() {
        Form input = newForm("New staff account");
        TextField name = input.add("name", "Name", new TextField()), email = input.add("email", "Email", new TextField()), phone = input.add("phone", "Phone", new TextField());
        PasswordField password = input.add("password", "First password (8 characters, a letter and a digit)", new PasswordField());
        ComboBox<Role> role = input.add("role", "Role", Ui.choice(List.of(Role.RECEPTIONIST, Role.HOUSEKEEPING), Ui::text));
        input.addSubmit("Create account", () -> saveStaff(new RegistrationForm(name.getText(), email.getText(), phone.getText(), password.getText()), role.getValue()));
        return input;
    }

    public void saveStaff(RegistrationForm account, Role role) {
        change(() -> accountService.createStaff(managerId(), account, role, hotelId()), this::showStaff, "The account is created.");
    }

    private void showMember(User member) {
        VBox card = Ui.card(member.getName(), Ui.label(Ui.text(member.getRole()) + ", " + (member.isActive() ? "active" : "inactive"), "status"),
                Ui.label(member.getEmail(), "hint"), Ui.label(member.getPhone() == null ? "" : member.getPhone(), "hint"));
        if (member.getRole() == Role.MANAGER) card.getChildren().add(Ui.label("Only an administrator changes the account of a manager.", "hint"));
        else card.getChildren().add(Ui.button(member.isActive() ? "Deactivate account" : "Activate account", () -> {
            form = null;
            change(() -> accountService.setActive(managerId(), member.getId(), !member.isActive()), this::showStaff,
                    "The account of " + member.getName() + (member.isActive() ? " is deactivated." : " is active again."));
        }));
        if (member.getRole() != Role.MANAGER) card.getChildren().add(Ui.button("Send password reset", () -> {
            form = null;
            change(() -> accountService.resetPassword(member.getEmail()), this::showStaff, "A reset link was sent to " + member.getEmail() + ".");
        }));
        side.getChildren().setAll(card, Ui.button("New staff account", this::showStaff));
    }

    // ---------------------------------------------------------------- UC-29 and UC-30: report and reviews
    /** The report of this month and the reviews of the hotel. */
    public void showReport() {
        LocalDate today = LocalDate.now();
        showReport(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()));
    }

    private void showReport(LocalDate first, LocalDate last) {
        Report report = reportService.hotelReport(hotelId(), Ui.period(first, last));
        from = first; to = last;
        newPage();
        DatePicker start = new DatePicker(first), end = new DatePicker(last);
        start.setAccessibleText("First day"); end.setAccessibleText("Last day");
        Button show = Ui.button("Show report", () -> { form = null; attempt(() -> showReport(start.getValue(), end.getValue())); });
        show.getStyleClass().add("primary");
        Map<String, Double> counts = new LinkedHashMap<>();
        reportService.countByStatus(hotelId(), Ui.period(first, last)).forEach((status, count) -> counts.put(Ui.text(status), count.doubleValue()));
        VBox statuses = Ui.bars("Reservations by status", counts, 0, count -> String.valueOf(count.intValue()));
        statuses.getStyleClass().add("wide");
        FlowPane bar = new FlowPane(12, 8, new Label("From"), start, new Label("to"), end, show, Ui.button("Export as CSV", () -> {
            form = null;
            attempt(() -> { String notice = Ui.exportReport(report, message.getScene().getWindow()); if (notice != null) Form.show(message, notice, "notice"); });
        }));
        bar.setAlignment(Pos.CENTER);
        window.show(Ui.page("Hotel reports and reviews", bar, message, Ui.figures(report), statuses, reviews()));
    }

    private Node reviews() {
        List<Review> reviews = managementService.findReviews(hotelId());
        VBox card = Ui.card("Reviews of the hotel");
        card.getStyleClass().add("wide");
        if (reviews.isEmpty()) card.getChildren().add(Ui.label("There are no reviews yet.", "hint"));
        for (Review review : reviews) {
            VBox line = new VBox(6, Ui.label(Ui.stars(review.getRating()) + "  Reservation " + review.getReservationId(), "caption"), Ui.label(review.getComment() == null ? "" : review.getComment()));
            line.getStyleClass().add("line");
            if (review.getManagerReply() != null) line.getChildren().add(Ui.label("Reply of the hotel: " + review.getManagerReply(), "hint"));
            Button reply = Ui.button(review.getManagerReply() == null ? "Reply" : "Change reply", () -> line.getChildren().set(line.getChildren().size() - 1, replyForm(review)));
            reply.setAccessibleText("Reply to the review of reservation " + review.getReservationId());
            line.getChildren().add(reply);
            card.getChildren().add(line);
        }
        return card;
    }

    private Form replyForm(Review review) {
        Form input = newForm("Reply to the guest");
        TextArea text = input.add("text", "Reply (everybody can read it)", new TextArea(review.getManagerReply() == null ? "" : review.getManagerReply()));
        text.setPrefRowCount(3); text.setWrapText(true);
        input.addSubmit("Send reply", () -> replyToReview(review.getId(), text.getText()));
        return input;
    }

    public void replyToReview(long reviewId, String text) {
        change(() -> managementService.replyToReview(managerId(), reviewId, text), () -> showReport(from, to), "The reply is saved and the guest is notified.");
    }
}
