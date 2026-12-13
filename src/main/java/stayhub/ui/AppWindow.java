package stayhub.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.InputEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Stage;
import javafx.util.Duration;
import stayhub.model.User;
import stayhub.service.AccessControl;
import stayhub.service.PaymentDeclinedException;

/**
 * The application window that all screens share. It shows the page of the current screen under a header and keeps the
 * session: the logged-in user, who is logged out after 30 minutes without activity.
 */
public class AppWindow {
    private static final Duration SESSION_LENGTH = Duration.minutes(30);

    private record MenuItem(Predicate<User> shownTo, Runnable page) { }

    private final Map<String, MenuItem> menu = new LinkedHashMap<>();
    private final Map<MenuItem, Button> menuButtons = new LinkedHashMap<>();
    private final AccessControl access;                  // the services ask it who is logged in
    private User user;
    private Runnable afterLogin;
    private ScrollPane content;
    private Label userName;
    private PauseTransition inactivity;
    private Runnable loginPage;

    public AppWindow(AccessControl access) { this.access = access; }

    /** Adds a page to the header. The predicate decides for which user it is shown; the user is null before the login. */
    public void addMenuItem(String text, Predicate<User> shownTo, Runnable page) { menu.put(text, new MenuItem(shownTo, page)); }

    /** Builds the window. The controls are created here and not in the constructor, so the application also runs without a display. */
    public void open(Stage stage, Runnable loginPage) {
        this.loginPage = loginPage;
        access.enforce();
        Label brand = new Label("StayHub");
        brand.getStyleClass().add("brand");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        userName = new Label();
        HBox header = new HBox(12, brand, space, userName);
        header.getStyleClass().add("header");
        header.setAlignment(Pos.CENTER_LEFT);
        menu.forEach((text, item) -> {
            Button button = Ui.button(text, item.page());
            menuButtons.put(item, button);
            header.getChildren().add(button);
        });
        content = new ScrollPane();
        content.setFitToWidth(true);
        BorderPane root = new BorderPane(content);
        root.setTop(header);
        Scene scene = new Scene(root, 1120, 780);
        scene.getStylesheets().add(AppWindow.class.getResource("/stayhub.css").toExternalForm());
        inactivity = new PauseTransition(SESSION_LENGTH);
        inactivity.setOnFinished(event -> logOut());
        scene.addEventFilter(InputEvent.ANY, event -> { if (user != null) inactivity.playFromStart(); });
        showUser();
        stage.setTitle("StayHub");
        stage.setScene(scene);
        stage.show();
    }

    /** Shows the page of a screen. */
    public void show(Node page) {
        content.setContent(page);
        content.setVvalue(0);
    }

    /** The logged-in user, or null. */
    public User getUser() { return user; }

    /** Starts the session of a user, or shows the changed name of the same user. */
    public void logIn(User user) {
        this.user = user;
        access.logIn(user.getId());
        inactivity.playFromStart();
        showUser();
    }

    public void logOut() {
        user = null;
        access.logOut();
        afterLogin = null;
        inactivity.stop();
        showUser();
        loginPage.run();
    }

    /** Asks a visitor to log in and then continues with the page. */
    public void logInFirst(Runnable page) {
        loginPage.run();
        afterLogin = page;
    }

    /** The page to continue with after the login, or null. It is returned once. */
    Runnable takeAfterLogin() {
        Runnable page = afterLogin;
        afterLogin = null;
        return page;
    }

    private void showUser() {
        userName.setText(user == null ? "" : user.getName());
        menuButtons.forEach((item, button) -> { boolean shown = item.shownTo().test(user); button.setVisible(shown); button.setManaged(shown); });
    }

    /** The text to show for an exception of a service. Only a broken rule explains itself to the user; the rule numbers of the report are left out. */
    static String messageOf(RuntimeException exception) {
        if (exception instanceof IllegalArgumentException || exception instanceof IllegalStateException || exception instanceof SecurityException
                || exception instanceof PaymentDeclinedException || exception.getClass().getPackageName().equals("stayhub.model")) {
            return exception.getMessage().replaceAll(" \\((CON|CR)-\\d+\\)$", "");
        }
        exception.printStackTrace();
        return "The action could not be completed. Please try again.";
    }
}
