package stayhub.ui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** A card with labelled fields, an error text under each field and one submit button. All screens use it. */
class Form extends VBox {
    private final Map<String, Label> errors = new HashMap<>();
    private final Label message = new Label();
    private final Consumer<Form> beforeSubmit;

    /** The consumer is called before every submit, so that a screen knows which form has to show an error. */
    Form(String title, Consumer<Form> beforeSubmit) {
        super(6);
        this.beforeSubmit = beforeSubmit;
        getStyleClass().add("card");
        getChildren().add(Ui.label(title, "card-title"));
        message.setWrapText(true);
    }

    <T extends Region> T add(String field, String caption, T input) {
        Label label = new Label(caption);
        label.setLabelFor(input);
        input.setMaxWidth(Double.MAX_VALUE);
        Label error = Ui.label("", "error");
        hide(error);
        errors.put(field, error);
        getChildren().addAll(label, input, error);
        return input;
    }

    Button addSubmit(String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("primary");
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> submit(action));
        for (Node node : getChildren()) if (node instanceof TextField) ((TextField) node).setOnAction(event -> button.fire());   // Enter submits
        hide(message);
        getChildren().addAll(message, button);
        return button;
    }

    private void submit(Runnable action) {
        beforeSubmit.accept(this);
        errors.values().forEach(Form::hide);
        hide(message);
        action.run();
    }

    /** Shows an error under the field, or above the button if the form has no such field. */
    void showError(String field, String text) { show(errors.getOrDefault(field, message), text, "error"); }
    void showNotice(String text) { show(message, text, "notice"); }

    static void show(Label label, String text, String style) {
        label.getStyleClass().removeAll("error", "notice");
        label.getStyleClass().add(style);
        label.setText(text); label.setVisible(true); label.setManaged(true);
    }

    static void hide(Label label) { label.setVisible(false); label.setManaged(false); }
}
