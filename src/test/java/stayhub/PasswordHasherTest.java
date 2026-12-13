package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import stayhub.util.PasswordHasher;

class PasswordHasherTest {
    @Test void correctPasswordMatches() { assertTrue(PasswordHasher.matches("Secret123", PasswordHasher.hash("Secret123"))); }
    @Test void wrongPasswordDoesNotMatch() { assertFalse(PasswordHasher.matches("secret123", PasswordHasher.hash("Secret123"))); }
    @Test void hashesAreSalted() { assertNotEquals(PasswordHasher.hash("Secret123"), PasswordHasher.hash("Secret123")); }
    @Test void badStoredValueNeverMatches() { assertFalse(PasswordHasher.matches("x", "not-a-hash")); assertFalse(PasswordHasher.matches(null, "1:a:b")); }
}
