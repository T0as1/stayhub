package stayhub.util;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Salted PBKDF2 password hashing (CON-4). Stored form: iterations:salt:hash (Base64). */
public final class PasswordHasher {
    private static final int ITERATIONS = 120_000, KEY_BITS = 256, SALT_BYTES = 16;
    private PasswordHasher() { }

    public static String hash(String password) {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return ITERATIONS + ":" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(derive(password, salt, ITERATIONS));
    }

    public static boolean matches(String password, String stored) {
        if (password == null || stored == null) return false;
        String[] p = stored.split(":");
        if (p.length != 3) return false;
        byte[] expected = Base64.getDecoder().decode(p[2]);
        byte[] actual = derive(password, Base64.getDecoder().decode(p[1]), Integer.parseInt(p[0]));
        return java.security.MessageDigest.isEqual(expected, actual);   // constant-time comparison
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)).getEncoded();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
