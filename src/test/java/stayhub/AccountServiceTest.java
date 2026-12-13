package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;

class AccountServiceTest {
    @TempDir Path dir;

    @Test void registerThenLogin() {
        TestApp t = new TestApp(dir);
        Guest g = t.app.accountService.register(new RegistrationForm("Mona", "mona@test.com", "0100", "Secret123"));
        assertEquals(Role.GUEST, g.getRole());
        assertEquals(g.getId(), t.app.accountService.login("MONA@test.com", "Secret123").getId());
    }

    @Test void registrationRulesAreEnforced() {
        TestApp t = new TestApp(dir);
        t.app.accountService.register(new RegistrationForm("Mona", "mona@test.com", "0100", "Secret123"));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.register(new RegistrationForm("Again", "mona@test.com", "0100", "Secret123")));   // duplicate email
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.register(new RegistrationForm("X", "not-an-email", "0100", "Secret123")));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.register(new RegistrationForm("X", "x@test.com", "0100", "short1")));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.register(new RegistrationForm("X", "y@test.com", "0100", "onlyletters")));
    }

    @Test void loginGivesTheSameErrorForAWrongEmailAndAWrongPassword() {
        TestApp t = new TestApp(dir);
        t.app.accountService.register(new RegistrationForm("Mona", "mona@test.com", "0100", "Secret123"));
        String a = assertThrows(IllegalArgumentException.class, () -> t.app.accountService.login("mona@test.com", "wrong")).getMessage();
        String b = assertThrows(IllegalArgumentException.class, () -> t.app.accountService.login("nobody@test.com", "Secret123")).getMessage();
        assertEquals(a, b);
    }

    @Test void resetLinkWorksOnceAndExpiresAfter30Minutes() {
        TestApp t = new TestApp(dir);
        t.app.accountService.register(new RegistrationForm("Mona", "mona@test.com", "0100", "Secret123"));
        t.app.accountService.resetPassword("mona@test.com");
        String line = t.app.notificationService.getOutbox().get(0);
        String token = line.substring(line.indexOf("token=") + 6, line.indexOf(" (valid"));
        t.app.accountService.completeReset(token, "NewSecret456");
        assertNotNull(t.app.accountService.login("mona@test.com", "NewSecret456"));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.completeReset(token, "Another789"));        // second use
        t.app.accountService.resetPassword("mona@test.com");
        String line2 = t.app.notificationService.getOutbox().get(1);
        String token2 = line2.substring(line2.indexOf("token=") + 6, line2.indexOf(" (valid"));
        t.clock.advance(java.time.Duration.ofMinutes(31));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.completeReset(token2, "Another789"));        // expired
    }

    @Test void aRefusedPasswordDoesNotUseUpTheResetLink() {
        TestApp t = new TestApp(dir);
        t.newGuest("Sara Guest");
        t.app.accountService.resetPassword("sara.guest@test.com");
        String line = t.app.notificationService.getOutbox().get(0);
        String token = line.substring(line.indexOf("token=") + 6, line.indexOf(" (valid"));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.completeReset(token, "weak"));
        t.app.accountService.completeReset(token, "NewSecret456");
        assertNotNull(t.app.accountService.login("sara.guest@test.com", "NewSecret456"));
    }

    @Test void theProfileKeepsAName() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Sara Guest");
        t.app.accountService.updateProfile(g.getId(), " Sara Ali ", "0122");
        User saved = t.app.accountService.login("sara.guest@test.com", "Password1");
        assertEquals("Sara Ali", saved.getName());
        assertEquals("0122", saved.getPhone());
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.updateProfile(g.getId(), "  ", "0122"));
    }

    @Test void thePasswordCanBeChangedWithTheCurrentOne() {
        TestApp t = new TestApp(dir);
        Guest g = t.newGuest("Sara Guest");
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.changePassword(g.getId(), "WrongOne1", "NewPassword2"));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.changePassword(g.getId(), "Password1", "weak"));
        t.app.accountService.changePassword(g.getId(), "Password1", "NewPassword2");
        assertNotNull(t.app.accountService.login("sara.guest@test.com", "NewPassword2"));
        assertThrows(IllegalArgumentException.class, () -> t.app.accountService.login("sara.guest@test.com", "Password1"));
    }
}
