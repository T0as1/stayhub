package stayhub.ui;

import java.time.Duration;
import java.time.LocalDateTime;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import stayhub.model.*;
import stayhub.service.BookingService;

/** Booking summary with the countdown of the hold, and payment (Figure 17.4, UC-08 and UC-09). */
public class BookingUI {
    private final BookingService bookingService;
    private final AppWindow window;

    private Reservation reservation;                     // the held reservation of the summary page
    private PaymentForm payment;
    private Label countdown;
    private Timeline timer;

    public BookingUI(BookingService bookingService, AppWindow window) {
        this.bookingService = bookingService; this.window = window;
    }

    // ---------------------------------------------------------------- user events
    /** Holds the rooms and shows the summary. The hotel page shows the message if the hold is refused. */
    public void selectRooms(BookingRequest request) { showSummary(bookingService.createReservation(request.guestId(), request)); }

    public void confirmAndPay(PaymentDetails details) {
        try {
            showConfirmation(bookingService.confirmAndPay(reservation.getId(), details));
        } catch (RuntimeException exception) {
            stopPayment();                               // a declined payment and an ended hold both release the rooms
            showError(AppWindow.messageOf(exception));
        }
    }

    // ---------------------------------------------------------------- views
    public void showSummary(Reservation held) {
        reservation = held;
        Hotel hotel = bookingService.findHotel(held.getHotelId());
        countdown = Ui.label("", "countdown");
        VBox summary = Ui.card(hotel.getName(), Ui.label(Ui.count(held.getRooms().size(), "room") + ", " + bookingService.findRoomType(held).getName() + ", " + Ui.count(held.getGuestCount(), "guest")),
                Ui.label(Ui.stay(held.getRange())), countdown, Ui.invoice(bookingService.previewInvoice(held.getId())), Ui.label("Cancellation policy", "caption"), Ui.label(Ui.policy(held.getPolicy())));
        if (held.getSpecialRequests() != null) summary.getChildren().addAll(Ui.label("Special requests", "caption"), Ui.label(held.getSpecialRequests()));
        summary.getStyleClass().add("main");
        payment = new PaymentForm("Payment", "Confirm and pay", this::confirmAndPay);
        window.show(Ui.page("Your booking", Ui.row(summary, payment)));
        startCountdown();
    }

    private void startCountdown() {
        if (timer != null) timer.stop();
        timer = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), event -> showRemainingTime()));
        timer.setCycleCount(Timeline.INDEFINITE);
        showRemainingTime();
        timer.play();
    }

    private void showRemainingTime() {
        if (countdown.getScene() == null) { timer.stop(); return; }                                        // the user left the page
        long seconds = Duration.between(LocalDateTime.now(), reservation.getHoldExpiresAt()).toSeconds();
        if (seconds > 0) { countdown.setText(String.format("Your rooms are held for %d:%02d minutes", seconds / 60, seconds % 60)); return; }
        stopPayment();
        showError("The hold has ended and the rooms are free again. Please search and book again.");
    }

    private void stopPayment() {
        timer.stop();
        countdown.setText("The rooms are no longer held");
        payment.close();
    }

    public void showConfirmation(Invoice invoice) {
        timer.stop();
        VBox card = Ui.card("Reservation " + reservation.getId() + " is confirmed", Ui.label(bookingService.findHotel(reservation.getHotelId()).getName() + ", " + Ui.stay(reservation.getRange())),
                Ui.invoice(invoice), Ui.label("The amount was charged. You can change or cancel the reservation under My reservations.", "notice"));
        card.getStyleClass().add("main");
        window.show(Ui.page("Thank you for your booking", Ui.row(card)));
    }

    public void showError(String message) { payment.showError("", message); }
}
