package stayhub.ui;

import java.math.BigDecimal;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import stayhub.model.*;
import stayhub.service.BookingService;
import stayhub.service.ComplaintService;

/** The reservations of the guest and everything the guest does with them (Figure 17.5, UC-07, UC-10 to UC-13 and UC-37). */
public class ReservationUI {
    private final BookingService bookingService;
    private final ComplaintService complaintService;
    private final BookingUI bookingUI;
    private final AppWindow window;

    private Reservation reservation;                     // the selected reservation
    private ChangeRequest change;                        // the change whose price is shown
    private VBox details;
    private Label message;
    private VBox panel;                                  // the action that the guest chose

    public ReservationUI(BookingService bookingService, ComplaintService complaintService, BookingUI bookingUI, AppWindow window) {
        this.bookingService = bookingService; this.complaintService = complaintService; this.bookingUI = bookingUI; this.window = window;
    }

    // ---------------------------------------------------------------- UC-07
    public void showMyReservations() { showMyReservations(0, null); }

    private void showMyReservations(long selectedId, String notice) {
        List<Reservation> reservations = bookingService.findReservations(window.getUser().getId());
        if (reservations.isEmpty()) {
            window.show(Ui.page("My reservations", Ui.row(Ui.card("You have no reservations yet", Ui.label("Search for a hotel to make your first booking.")))));
            return;
        }
        TableView<Reservation> table = new TableView<>();
        table.getColumns().add(Ui.column("No.", 50, r -> String.valueOf(r.getId())));
        table.getColumns().add(Ui.column("Hotel", 150, r -> bookingService.findHotel(r.getHotelId()).getName()));
        table.getColumns().add(Ui.column("Check-in", 100, r -> Ui.date(r.getCheckIn())));
        table.getColumns().add(Ui.column("Check-out", 100, r -> Ui.date(r.getCheckOut())));
        table.getColumns().add(Ui.column("Status", 95, r -> Ui.text(r.getStatus())));
        table.getItems().addAll(reservations);
        table.setPrefWidth(515); table.setMinWidth(515); table.setPrefHeight(560);
        details = new VBox(8);
        details.getStyleClass().addAll("card", "main");
        table.getSelectionModel().selectedItemProperty().addListener((property, before, selected) -> { if (selected != null) showDetails(selected); });
        window.show(Ui.page("My reservations", Ui.row(table, details)));
        table.getSelectionModel().select(reservations.stream().filter(r -> r.getId() == selectedId).findFirst().orElse(reservations.get(0)));
        if (notice != null) Form.show(message, notice, "notice");
    }

    private void showDetails(Reservation selected) {
        reservation = selected;
        message = Ui.label("");
        Form.hide(message);
        panel = new VBox(8);
        FlowPane actions = new FlowPane(8, 8);
        ReservationStatus status = selected.getStatus();
        if (status == ReservationStatus.PENDING) actions.getChildren().add(Ui.button("Continue to payment", () -> bookingUI.showSummary(reservation)));
        if (status == ReservationStatus.CONFIRMED) actions.getChildren().add(Ui.button("Change", this::showChangeForm));
        if (status == ReservationStatus.PENDING || status == ReservationStatus.CONFIRMED) actions.getChildren().add(Ui.button("Cancel reservation", this::requestCancel));
        if (status != ReservationStatus.PENDING && status != ReservationStatus.EXPIRED) actions.getChildren().addAll(Ui.button("Invoice", this::showInvoice), Ui.button("Report a problem", this::showComplaint));
        if (status == ReservationStatus.COMPLETED) actions.getChildren().add(Ui.button("Write a review", this::showReviewForm));
        details.getChildren().setAll(Ui.label("Reservation " + selected.getId() + ": " + bookingService.findHotel(selected.getHotelId()).getName(), "card-title"), Ui.label(Ui.text(status), "status"),
                Ui.label(Ui.stay(selected.getRange())), Ui.label(Ui.count(selected.getRooms().size(), "room") + ", " + bookingService.findRoomType(selected).getName() + ", " + Ui.count(selected.getGuestCount(), "guest")),
                Ui.label("Price before tax: " + Ui.money(selected.getTotalPrice())), Ui.label(Ui.policy(selected.getPolicy()), "hint"), actions, message, panel);
    }

    private void showPanel(Node... content) {
        Form.hide(message);
        for (Node node : content) if (node instanceof Form) node.getStyleClass().setAll("panel");
        panel.getChildren().setAll(content);
    }

    /** Shows why an action was refused. */
    public void showMessage(String text) { Form.show(message, text, "error"); }

    private void attempt(Runnable action) {
        Form.hide(message);
        try { action.run(); }
        catch (RuntimeException exception) { showMessage(AppWindow.messageOf(exception)); }
    }

    // ---------------------------------------------------------------- UC-10
    private void showChangeForm() {
        Form form = new Form("Change the reservation", submitted -> { });
        DatePicker checkIn = form.add("checkIn", "New check-in", new DatePicker(reservation.getCheckIn()));
        DatePicker checkOut = form.add("checkOut", "New check-out", new DatePicker(reservation.getCheckOut()));
        ComboBox<RoomType> type = form.add("type", "Room type", Ui.choice(bookingService.findRoomTypes(reservation.getHotelId()), t -> t.getName() + ", up to " + Ui.count(t.getCapacity(), "guest") + " per room"));
        long current = bookingService.findRoomType(reservation).getId();
        type.getItems().stream().filter(t -> t.getId() == current).findFirst().ifPresent(type::setValue);
        form.addSubmit("Show the price", () -> attempt(() -> requestChange(new ChangeRequest(new DateRange(checkIn.getValue(), checkOut.getValue()), type.getValue().getId()))));
        showPanel(form);
    }

    public void requestChange(ChangeRequest request) {
        attempt(() -> {
            BigDecimal difference = bookingService.quoteChange(reservation.getId(), request);
            change = request;
            showDifference(difference);
        });
    }

    public void showDifference(BigDecimal difference) {
        Label text = Ui.label("New stay: " + Ui.stay(change.newRange()));
        if (difference.signum() > 0) {
            PaymentForm payment = new PaymentForm("To pay now, tax included: " + Ui.money(difference), "Confirm and pay", this::confirmChange);
            showPanel(text, payment);
        } else {
            showPanel(text, Ui.label("This change costs nothing."), Ui.button("Confirm the change", () -> confirmChange(null)));
        }
    }

    public void confirmChange(PaymentDetails paymentDetails) {
        attempt(() -> {
            bookingService.modifyReservation(reservation.getId(), change, paymentDetails);
            showMyReservations(reservation.getId(), "The reservation was changed.");
        });
    }

    // ---------------------------------------------------------------- UC-11
    public void requestCancel() { attempt(() -> showRefund(bookingService.quoteRefund(reservation.getId()))); }

    public void showRefund(BigDecimal refund) {
        showPanel(Ui.label("Cancel this reservation?", "card-title"), Ui.label("You get back " + Ui.money(refund) + ". A cancelled reservation cannot be restored."),
                new FlowPane(8, 8, Ui.button("Yes, cancel it", this::confirmCancel), Ui.button("Keep the reservation", () -> showPanel())));
    }

    public void confirmCancel() {
        attempt(() -> {
            BigDecimal refund = bookingService.cancelReservation(reservation.getId());
            showMyReservations(reservation.getId(), "The reservation was cancelled. Refund: " + Ui.money(refund) + ".");
        });
    }

    // ---------------------------------------------------------------- UC-12
    public void showInvoice() {
        attempt(() -> {
            Invoice invoice = bookingService.findInvoice(reservation.getId());
            if (invoice == null) { showPanel(); showMessage("This reservation was not paid, so it has no invoice."); }
            else showPanel(Ui.label("Invoice " + invoice.getId(), "card-title"), Ui.invoice(invoice));
        });
    }

    // ---------------------------------------------------------------- UC-13
    private void showReviewForm() {
        Form form = new Form("Write a review", submitted -> { });
        ComboBox<Integer> rating = form.add("rating", "Rating (1 to 5)", new ComboBox<>());
        rating.getItems().addAll(5, 4, 3, 2, 1);
        rating.setValue(5);
        TextArea comment = form.add("comment", "Comment", textArea());
        form.addSubmit("Publish review", () -> writeReview(rating.getValue(), comment.getText()));
        showPanel(form);
    }

    public void writeReview(int rating, String comment) {
        attempt(() -> {
            bookingService.writeReview((Guest) window.getUser(), reservation.getId(), rating, comment.trim());
            showMyReservations(reservation.getId(), "Thank you. Your review was published.");
        });
    }

    // ---------------------------------------------------------------- UC-37
    private void showComplaint() {
        attempt(() -> {
            Complaint complaint = complaintService.findComplaint(reservation.getId());
            Form form = new Form("Report a problem", submitted -> { });
            TextArea text = form.add("text", "What went wrong? (10 to 1,000 characters)", textArea());
            form.addSubmit("Send to support", () -> reportProblem(text.getText()));
            if (complaint == null) { showPanel(form); return; }
            VBox earlier = new VBox(6, Ui.label("Your report: " + Ui.text(complaint.getStatus()), "card-title"), Ui.label(complaint.getText()));
            if (complaint.getResolution() != null) earlier.getChildren().addAll(Ui.label("Answer of the support team", "caption"), Ui.label(complaint.getResolution()));
            if (complaint.getStatus() == ComplaintStatus.RESOLVED) earlier.getChildren().add(Ui.button("The answer is fine, close the report", () -> closeComplaint(complaint.getId())));
            if (complaint.getStatus() == ComplaintStatus.CLOSED) showPanel(earlier, form); else showPanel(earlier);
        });
    }

    private void closeComplaint(long complaintId) {
        attempt(() -> {
            complaintService.close(window.getUser().getId(), complaintId);
            showMyReservations(reservation.getId(), "Thank you. The report is closed.");
        });
    }

    public void reportProblem(String text) {
        attempt(() -> {
            complaintService.submitComplaint((Guest) window.getUser(), reservation.getId(), text);
            showMyReservations(reservation.getId(), "Your report was sent to the support team.");
        });
    }

    private static TextArea textArea() {
        TextArea area = new TextArea();
        area.setPrefRowCount(4);
        area.setWrapText(true);
        return area;
    }
}
