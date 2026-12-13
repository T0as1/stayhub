package stayhub.ui;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import stayhub.model.*;
import stayhub.service.FrontDeskService;

/** Front desk, check-out and housekeeping board of one hotel (Figures 17.6 to 17.8, UC-17 to UC-23). */
public class FrontDeskUI {
    private final FrontDeskService frontDeskService;
    private final AppWindow window;

    private LocalDate day = LocalDate.now();             // of the lists on the front desk page
    private Reservation reservation;                     // the selected reservation, the stay of the bill or the walk-in
    private VBox lists;
    private VBox details;
    private Form form;                                   // the form that shows an error, or null
    private Label message;                               // shows the message of every other action

    public FrontDeskUI(FrontDeskService frontDeskService, AppWindow window) {
        this.frontDeskService = frontDeskService; this.window = window;
    }

    private long staffId() { return window.getUser().getId(); }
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

    /** Shows why an action was refused, in the form that was submitted or above the buttons. */
    public void showMessage(String text) { if (form != null) form.showError("", text); else Form.show(message, text, "error"); }

    // ---------------------------------------------------------------- UC-17: front desk page
    public void showFrontDesk() {
        day = LocalDate.now();
        showFrontDesk(null);
    }

    private void showFrontDesk(String notice) {
        newPage();
        DatePicker date = new DatePicker(day);
        TextField search = new TextField();
        search.setPromptText("Number or guest name");
        date.setAccessibleText("Day"); search.setAccessibleText("Find a reservation of the day");
        date.setOnAction(event -> { if (date.getValue() != null) { day = date.getValue(); showArrivals(); } });
        Runnable find = () -> { if (search.getText().isBlank()) showArrivals(); else showReservations(search.getText()); };
        search.setOnAction(event -> find.run());
        Button walkIn = Ui.button("New walk-in", this::enterWalkIn);
        walkIn.getStyleClass().add("primary");
        FlowPane bar = new FlowPane(12, 8, date, search, Ui.button("Find", find), walkIn);
        bar.setAlignment(javafx.geometry.Pos.CENTER);
        lists = new VBox(10);
        details = new VBox(8);
        details.getStyleClass().addAll("card", "side");
        window.show(Ui.page("Front desk", bar, Ui.row(lists, details)));
        showArrivals();
        if (notice != null) Form.show(message, notice, "notice");
    }

    /** The arrivals and the departures of the day. */
    public void showArrivals() {
        details.getChildren().setAll(Ui.label("Select a reservation", "card-title"), message);
        lists.getChildren().setAll(Ui.label("Arrivals on " + Ui.date(day), "card-title"), table(frontDeskService.findArrivals(hotelId(), day), "No arrivals"),
                Ui.label("Departures on " + Ui.date(day), "card-title"), table(frontDeskService.findDepartures(hotelId(), day), "No departures"));
    }

    /** The reservations of the day, in any status, whose number or guest name contains the text. */
    public void showReservations(String text) {
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        List<Reservation> found = frontDeskService.findReservations(hotelId(), day).stream()
                .filter(r -> String.valueOf(r.getId()).equals(wanted) || guestName(r).toLowerCase(Locale.ROOT).contains(wanted)).toList();
        details.getChildren().setAll(Ui.label("Select a reservation", "card-title"), message);
        lists.getChildren().setAll(Ui.label("Reservations on " + Ui.date(day) + " that match \"" + text.trim() + "\"", "card-title"), table(found, "No reservation of this day matches"));
    }

    private String guestName(Reservation r) { return frontDeskService.findGuest(r).getName(); }

    private TableView<Reservation> table(List<Reservation> reservations, String empty) {
        TableView<Reservation> table = new TableView<>();
        table.getColumns().add(Ui.column("No.", 50, r -> String.valueOf(r.getId())));
        table.getColumns().add(Ui.column("Guest", 190, this::guestName));
        table.getColumns().add(Ui.column("Check-in", 105, r -> Ui.date(r.getCheckIn())));
        table.getColumns().add(Ui.column("Check-out", 105, r -> Ui.date(r.getCheckOut())));
        table.getColumns().add(Ui.column("Status", 110, r -> Ui.text(r.getStatus())));
        table.getItems().addAll(reservations);
        table.setPlaceholder(new Label(empty));
        table.setPrefWidth(600); table.setMinWidth(600); table.setPrefHeight(210);
        table.getSelectionModel().selectedItemProperty().addListener((property, before, selected) -> { if (selected != null) { Form.hide(message); showDetails(selected); } });
        return table;
    }

    private void showDetails(Reservation selected) {
        reservation = selected;
        User guest = frontDeskService.findGuest(selected);
        boolean staying = selected.getStatus() == ReservationStatus.CHECKED_IN;
        FlowPane actions = new FlowPane(8, 8);
        if (selected.getStatus() == ReservationStatus.CONFIRMED) actions.getChildren().add(primary("Check in", this::confirmCheckIn));
        if (staying) actions.getChildren().add(primary("Bill and check-out", this::startCheckOut));
        details.getChildren().setAll(Ui.label("Reservation " + selected.getId() + ": " + guest.getName(), "card-title"), Ui.label(Ui.text(selected.getStatus()), "status"),
                Ui.label(Ui.stay(selected.getRange())), Ui.label(Ui.count(selected.getRooms().size(), "room") + ", " + Ui.count(selected.getGuestCount(), "guest") + ", " + Ui.text(selected.getSource()).toLowerCase(Locale.ROOT)),
                Ui.label(guest.getEmail() + (guest.getPhone() == null || guest.getPhone().isBlank() ? "" : ", " + guest.getPhone()), "hint"));
        if (staying) details.getChildren().add(Ui.label(roomsOf(selected), "total"));
        if (selected.getSpecialRequests() != null) details.getChildren().add(Ui.label("Special requests: " + selected.getSpecialRequests()));
        details.getChildren().addAll(actions, message);
    }

    private String roomsOf(Reservation r) { return frontDeskService.findAssignedRooms(r).stream().map(room -> "Room " + room.getNumber() + " (floor " + room.getFloor() + ")").collect(Collectors.joining(", ")); }

    private static Button primary(String text, Runnable action) {
        Button button = Ui.button(text, action);
        button.getStyleClass().add("primary");
        return button;
    }

    // ---------------------------------------------------------------- UC-18
    public void confirmCheckIn() { attempt(() -> showRoom(frontDeskService.checkIn(staffId(), reservation.getId()))); }

    /** Shows the assigned room. The details also list the other rooms of a larger reservation. */
    public void showRoom(Room room) {
        long id = reservation.getId();
        showArrivals();
        frontDeskService.findReservations(hotelId(), LocalDate.now()).stream().filter(r -> r.getId() == id).findFirst().ifPresent(this::showDetails);
        Form.show(message, reservation.getRooms().size() == 1 ? "The guest is checked in. Please hand over the key of room " + room.getNumber() + "."
                : "The guest is checked in. Please hand over the keys of " + roomsOf(reservation) + ".", "notice");
    }

    // ---------------------------------------------------------------- UC-19 and UC-20: check-out page
    public void startCheckOut() { attempt(() -> showBill(frontDeskService.getFinalBill(reservation.getId()))); }

    public void showBill(Invoice bill) {
        newPage();
        VBox billCard = Ui.card("Bill of reservation " + reservation.getId(), Ui.label(guestName(reservation) + ", " + roomsOf(reservation)), Ui.label(Ui.stay(reservation.getRange())), Ui.bill(bill));
        billCard.getStyleClass().add("main");
        Form services = new Form("Add an extra service", submitted -> form = submitted);
        ComboBox<ExtraService> service = services.add("service", "Service", Ui.choice(frontDeskService.findServices(hotelId()), s -> s.getName() + ", " + Ui.money(s.getPrice())));
        Spinner<Integer> quantity = services.add("quantity", "Quantity", new Spinner<>(1, 99, 1));
        services.addSubmit("Add to the bill", () -> addService(service.getValue(), quantity.getValue()));
        VBox right = new VBox(16, services);
        if (bill.getTotal().signum() > 0) right.getChildren().add(new PaymentForm("Collect " + Ui.money(bill.getTotal()), "Pay and check out", submitted -> form = submitted, this::confirmCheckOut));
        else right.getChildren().add(Ui.card("Nothing is left to pay", primary("Check out", () -> { form = null; confirmCheckOut(null); }), message));
        window.show(Ui.page("Check-out", Ui.button("Back to the front desk", () -> showFrontDesk(null)), Ui.row(billCard, right)));
    }

    public void addService(ExtraService service, int quantity) {
        attempt(() -> {
            if (service == null) throw new IllegalArgumentException("Choose a service of the hotel");
            showBill(frontDeskService.addService(staffId(), reservation.getId(), service.getId(), quantity));
        });
    }

    public void confirmCheckOut(PaymentDetails details) { attempt(() -> showReceipt(frontDeskService.checkOut(staffId(), reservation.getId(), details))); }

    public void showReceipt(Invoice receipt) {
        VBox card = Ui.card("Receipt of invoice " + receipt.getId(), Ui.label(guestName(reservation) + ", " + Ui.stay(reservation.getRange())), Ui.invoice(receipt),
                Ui.label("Paid in full. The guest is checked out and housekeeping can clean: " + roomsOf(reservation) + ".", "notice"));
        card.getStyleClass().add("main");
        window.show(Ui.page("Check-out completed", Ui.row(card), Ui.button("Back to the front desk", () -> showFrontDesk(null))));
    }

    // ---------------------------------------------------------------- UC-21: walk-in
    public void enterWalkIn() {
        newPage();
        Form walkIn = new Form("Guest and room", submitted -> form = submitted);
        TextField name = walkIn.add("name", "Name", new TextField());
        TextField email = walkIn.add("email", "Email (an existing guest is found by the email)", new TextField());
        TextField phone = walkIn.add("phone", "Phone", new TextField());
        ComboBox<RoomType> type = walkIn.add("type", "Room type", Ui.choice(frontDeskService.findRoomTypes(hotelId()), t -> t.getName() + ", up to " + Ui.count(t.getCapacity(), "guest") + ", " + Ui.money(t.getBasePrice()) + " per night"));
        Spinner<Integer> quantity = walkIn.add("quantity", "Rooms", new Spinner<>(1, 20, 1));
        Spinner<Integer> guests = walkIn.add("guests", "Guests", new Spinner<>(1, 50, 1));
        DatePicker checkOut = walkIn.add("checkOut", "Check-out (the stay starts today)", new DatePicker(LocalDate.now().plusDays(1)));
        walkIn.addSubmit("Hold the room", () -> attempt(() -> {
            if (type.getValue() == null) throw new IllegalArgumentException("Choose a room type");
            showSummary(frontDeskService.createWalkIn(staffId(), new RegistrationForm(name.getText(), email.getText(), phone.getText(), null),
                    new BookingRequest(0, hotelId(), type.getValue().getId(), quantity.getValue(), new DateRange(LocalDate.now(), checkOut.getValue()), guests.getValue(), null, null)));
        }));
        window.show(Ui.page("New walk-in", Ui.button("Back to the front desk", () -> showFrontDesk(null)), Ui.row(walkIn)));
    }

    public void showSummary(Reservation held) {
        newPage();
        reservation = held;
        VBox summary = Ui.card("Walk-in " + held.getId() + ": " + guestName(held), Ui.label(Ui.stay(held.getRange())), Ui.label("The room is held until " + held.getHoldExpiresAt().toLocalTime().withNano(0) + ".", "countdown"),
                Ui.invoice(frontDeskService.previewInvoice(held.getId())), Ui.label(Ui.policy(held.getPolicy()), "hint"));
        summary.getStyleClass().add("main");
        window.show(Ui.page("New walk-in", Ui.row(summary, new PaymentForm("Payment", "Confirm and pay", submitted -> form = submitted, this::confirmWalkIn))));
    }

    public void confirmWalkIn(PaymentDetails details) {
        try { showInvoice(frontDeskService.confirmWalkIn(staffId(), reservation.getId(), details)); }
        catch (RuntimeException exception) {
            ((PaymentForm) form).close();                // a declined payment and an ended hold both release the room
            showMessage(AppWindow.messageOf(exception));
        }
    }

    public void showInvoice(Invoice invoice) {
        newPage();
        VBox card = Ui.card("Reservation " + reservation.getId() + " is confirmed", Ui.label(guestName(reservation) + ", " + Ui.stay(reservation.getRange())), Ui.invoice(invoice), message,
                primary("Check in now", () -> attempt(() -> {
                    Room room = frontDeskService.checkIn(staffId(), reservation.getId());
                    showFrontDesk(null);
                    showRoom(room);
                })));
        card.getStyleClass().add("main");
        window.show(Ui.page("Walk-in confirmed", Ui.row(card), Ui.button("Back to the front desk", () -> showFrontDesk(null))));
    }

    // ---------------------------------------------------------------- UC-22 and UC-23: housekeeping board
    public void showRooms() {
        newPage();
        List<Room> rooms = frontDeskService.findRooms(hotelId());
        HBox board = new HBox(12, boardColumn("Dirty", rooms, CleaningStatus.DIRTY, false), boardColumn("Being cleaned", rooms, CleaningStatus.CLEANING, false),
                boardColumn("Clean", rooms, CleaningStatus.CLEAN, false), boardColumn("Guest staying", rooms, null, true), boardColumn("Out of service", rooms, CleaningStatus.OUT_OF_SERVICE, false));
        board.setAlignment(javafx.geometry.Pos.TOP_CENTER);
        details = new VBox(8);
        details.setMaxWidth(420);
        window.show(Ui.page("Housekeeping", message, details, board));
    }

    private Node boardColumn(String title, List<Room> all, CleaningStatus status, boolean occupied) {
        List<Room> rooms = all.stream().filter(room -> room.isOccupied() == occupied && (status == null || room.getCleaningStatus() == status)).toList();
        VBox column = new VBox(8, Ui.label(title + " (" + rooms.size() + ")", "caption"));
        column.getStyleClass().add("board-column");
        for (Room room : rooms) {
            VBox card = new VBox(6, Ui.label("Room " + room.getNumber(), "card-title"), Ui.label("Floor " + room.getFloor(), "hint"));
            card.getStyleClass().add("board-card");
            if (status == CleaningStatus.DIRTY) card.getChildren().add(boardButton("Start cleaning", room, () -> setCleaningStatus(room.getId(), CleaningStatus.CLEANING)));
            if (status == CleaningStatus.CLEANING) card.getChildren().add(boardButton("Mark clean", room, () -> setCleaningStatus(room.getId(), CleaningStatus.CLEAN)));
            if (!occupied && status != CleaningStatus.OUT_OF_SERVICE) card.getChildren().add(boardButton("Report issue", room, () -> showIssueForm(room)));
            column.getChildren().add(card);
        }
        return column;
    }

    private static Button boardButton(String text, Room room, Runnable action) {
        Button button = Ui.button(text, action);
        button.setAccessibleText(text + ", room " + room.getNumber());
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }

    public void setCleaningStatus(long roomId, CleaningStatus status) {
        form = null;
        attempt(() -> {
            frontDeskService.updateCleaningStatus(staffId(), roomId, status);
            showRooms();
        });
    }

    private void showIssueForm(Room room) {
        Form issue = new Form("Maintenance issue in room " + room.getNumber(), submitted -> form = submitted);
        TextField description = issue.add("description", "What is wrong? The room is put out of service.", new TextField());
        issue.addSubmit("Report issue", () -> reportIssue(room.getId(), description.getText()));
        details.getChildren().setAll(issue);
        description.requestFocus();
    }

    public void reportIssue(long roomId, String description) {
        attempt(() -> {
            frontDeskService.reportIssue(staffId(), roomId, description);
            showRooms();
            Form.show(message, "The issue was reported. The room is out of service until the manager closes the issue.", "notice");
        });
    }
}
