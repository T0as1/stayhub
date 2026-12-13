package stayhub.ui;

import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import stayhub.model.RegistrationForm;
import stayhub.model.User;
import stayhub.service.AccountService;

/** Login, registration, password reset and profile (Figure 17.1, UC-01 to UC-04). */
public class AccountUI {
    private final AccountService accountService;
    private final AppWindow window;
    private Form form;                                   // the form that the user submitted last; it shows the errors

    public AccountUI(AccountService accountService, AppWindow window) {
        this.accountService = accountService; this.window = window;
    }

    private Form newForm(String title) { return new Form(title, submitted -> form = submitted); }

    // ---------------------------------------------------------------- views
    public void showLoginPage() { showLoginPage("", null); }

    private void showLoginPage(String email, String notice) {
        Form login = newForm("Log in");
        TextField loginEmail = login.add("email", "Email", new TextField(email));
        TextField loginPassword = login.add("password", "Password", new PasswordField());
        login.addSubmit("Log in", () -> submitLogin(loginEmail.getText(), loginPassword.getText()));
        Hyperlink forgotten = new Hyperlink("Forgot your password?");
        forgotten.setOnAction(event -> showResetPage(loginEmail.getText()));
        login.getChildren().add(forgotten);
        if (notice != null) login.showNotice(notice);

        Form registration = newForm("Create an account");
        TextField name = registration.add("name", "Name", new TextField());
        TextField newEmail = registration.add("email", "Email", new TextField());
        TextField phone = registration.add("phone", "Phone", new TextField());
        TextField newPassword = registration.add("password", "Password (8 characters or more, with a letter and a digit)", new PasswordField());
        registration.addSubmit("Register", () -> submitRegistration(new RegistrationForm(name.getText(), newEmail.getText(), phone.getText(), newPassword.getText())));
        window.show(Ui.page("Welcome to StayHub", Ui.row(login, registration)));
    }

    private void showResetPage(String email) {
        Form request = newForm("1. Request a reset link");
        TextField address = request.add("email", "Email", new TextField(email));
        request.addSubmit("Send link", () -> requestReset(address.getText()));

        Form reset = newForm("2. Set a new password");
        TextField link = reset.add("link", "Reset link from the message", new TextField());
        TextField password = reset.add("password", "New password", new PasswordField());
        reset.addSubmit("Save password", () -> submitNewPassword(link.getText(), password.getText()));
        Hyperlink back = new Hyperlink("Back to login");
        back.setOnAction(event -> showLoginPage());
        reset.getChildren().add(back);
        window.show(Ui.page("Reset your password", Ui.row(request, reset)));
    }

    public void showHomePage() {
        User user = window.getUser();
        VBox card = new VBox(10, new Label("Email: " + user.getEmail()), new Label("Phone: " + (user.getPhone() == null ? "" : user.getPhone())),
                new Label("Role: " + Ui.text(user.getRole())));
        card.getStyleClass().add("card");
        window.show(Ui.page("Welcome, " + user.getName(), Ui.row(card)));
    }

    /** UC-04: the page on which a logged-in user edits the profile. */
    public void showProfile() {
        User user = window.getUser();
        Form profile = newForm("Profile");
        TextField email = profile.add("email", "Email (cannot be changed)", new TextField(user.getEmail()));
        email.setDisable(true);
        TextField name = profile.add("name", "Name", new TextField(user.getName()));
        TextField phone = profile.add("phone", "Phone", new TextField(user.getPhone()));
        profile.addSubmit("Save profile", () -> saveProfile(name.getText(), phone.getText()));

        Form password = newForm("Password");
        TextField current = password.add("currentPassword", "Current password", new PasswordField());
        TextField changed = password.add("password", "New password", new PasswordField());
        password.addSubmit("Change password", () -> changePassword(current.getText(), changed.getText()));
        window.show(Ui.page("My profile", Ui.row(profile, password)));
    }

    /** Shows the message beside the field that caused it, or above the button if it belongs to no single field. */
    public void showError(String message) { form.showError(fieldOf(message), message); }

    // ---------------------------------------------------------------- user events
    public void submitRegistration(RegistrationForm registration) {
        attempt(() -> {
            accountService.register(registration);
            showLoginPage(registration.email(), "Your account was created. You can log in now.");
        });
    }

    public void submitLogin(String email, String password) {
        attempt(() -> {
            window.logIn(accountService.login(email.trim(), password));
            Runnable next = window.takeAfterLogin();
            if (next != null) next.run(); else showHomePage();
        });
    }

    public void requestReset(String email) {
        attempt(() -> {
            accountService.resetPassword(email.trim());
            form.showNotice("If an account has this email, a reset link was sent to it.");
        });
    }

    public void submitNewPassword(String link, String newPassword) {
        attempt(() -> {
            accountService.completeReset(tokenOf(link), newPassword);
            showLoginPage("", "Your password was changed. You can log in now.");
        });
    }

    public void saveProfile(String name, String phone) {
        attempt(() -> {
            User user = window.getUser();
            accountService.updateProfile(user.getId(), name, phone);
            user.updateProfile(name.trim(), phone);      // the session shows what was saved
            window.logIn(user);
            form.showNotice("Your profile was saved.");
        });
    }

    public void changePassword(String currentPassword, String newPassword) {
        attempt(() -> {
            accountService.changePassword(window.getUser().getId(), currentPassword, newPassword);
            form.showNotice("Your password was changed.");
        });
    }

    private void attempt(Runnable action) {
        try { action.run(); }
        catch (RuntimeException exception) { showError(AppWindow.messageOf(exception)); }
    }

    /** The field that a message of AccountService is about, or an empty text. */
    static String fieldOf(String message) {
        if (message.startsWith("Email or password")) return "";
        if (message.startsWith("Current password")) return "currentPassword";
        if (message.startsWith("Password")) return "password";
        if (message.startsWith("Name")) return "name";
        if (message.startsWith("The reset link")) return "link";
        return message.toLowerCase().contains("email") ? "email" : "";
    }

    /** The token of a reset link. The user may paste the whole message, the link or only the token. */
    static String tokenOf(String link) {
        return link.substring(link.indexOf("token=") < 0 ? 0 : link.indexOf("token=") + 6).trim().split("\\s")[0];
    }
}
