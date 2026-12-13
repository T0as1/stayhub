package stayhub.ui;

import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import stayhub.model.PaymentDetails;

/** The payment form of every screen that charges a card. Only the last four digits leave the form (CON-4). */
class PaymentForm extends Form {
    private final TextField holder;
    private final TextField number;
    private final Button button;

    PaymentForm(String title, String buttonText, Consumer<PaymentDetails> action) { this(title, buttonText, form -> { }, action); }

    PaymentForm(String title, String buttonText, Consumer<Form> beforeSubmit, Consumer<PaymentDetails> action) {
        super(title, beforeSubmit);
        getChildren().add(Ui.label("Payments are simulated. Do not enter a real card. A number that ends in 0000 is declined.", "hint"));
        holder = add("holder", "Name on the card", new TextField());
        number = add("number", "Card number (test number of 12 to 19 digits)", new TextField());
        button = addSubmit(buttonText, () -> {
            String digits = number.getText().replaceAll("[\\s-]", "");
            if (holder.getText().isBlank()) showError("holder", "Enter the name on the card");
            else if (!digits.matches("\\d{12,19}")) showError("number", "Enter a card number of 12 to 19 digits");
            else action.accept(new PaymentDetails("CARD", digits.substring(digits.length() - 4), holder.getText().trim()));
        });
    }

    /** No payment is possible any more, for example because the hold has ended. */
    void close() { holder.setDisable(true); number.setDisable(true); button.setDisable(true); }
}
