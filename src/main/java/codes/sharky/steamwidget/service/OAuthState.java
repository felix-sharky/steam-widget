package codes.sharky.steamwidget.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** The random {@code state} value of an OAuth round trip: created before the redirect, compared on the callback. */
public final class OAuthState {

    private static final SecureRandom RANDOM = new SecureRandom();

    private OAuthState() {
    }

    public static String newState() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** True when both values exist and are equal; compared in constant time. */
    public static boolean matches(Object expected, String actual) {
        if (expected == null || actual == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.toString().getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
}
