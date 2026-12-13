package stayhub.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AccountUITest {
    @Test void anErrorBelongsToTheFieldThatCausedIt() {
        assertEquals("name", AccountUI.fieldOf("Name is required"));
        assertEquals("email", AccountUI.fieldOf("Email is not valid"));
        assertEquals("email", AccountUI.fieldOf("This email is already registered"));
        assertEquals("password", AccountUI.fieldOf("Password needs 8 characters with a letter and a digit"));
        assertEquals("currentPassword", AccountUI.fieldOf("Current password is wrong"));
        assertEquals("link", AccountUI.fieldOf("The reset link is invalid or expired"));
        assertEquals("", AccountUI.fieldOf("Email or password incorrect"));                 // must not tell which one is wrong
    }

    @Test void theTokenIsFoundInTheLinkAndInTheWholeMessage() {
        assertEquals("abc-1", AccountUI.tokenOf(" abc-1 "));
        assertEquals("abc-1", AccountUI.tokenOf("stayhub://reset?token=abc-1"));
        assertEquals("abc-1", AccountUI.tokenOf("Password reset link: stayhub://reset?token=abc-1 (valid 30 minutes)"));
        assertEquals("", AccountUI.tokenOf(""));
    }
}
