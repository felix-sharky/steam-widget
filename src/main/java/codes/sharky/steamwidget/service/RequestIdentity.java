package codes.sharky.steamwidget.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.Optional;
import java.util.UUID;

/** Resolves who made a request: a native app's bearer token, or the cookie session of the web. */
public final class RequestIdentity {

    private RequestIdentity() {
    }

    public static Optional<String> steamId(HttpServletRequest request) {
        Object fromBearer = request.getAttribute(SessionAttributes.BEARER_STEAM_ID);
        if (fromBearer instanceof String steamId) {
            return Optional.of(steamId);
        }
        if (request.getAttribute(SessionAttributes.BEARER_ACCOUNT_ID) != null) {
            return Optional.empty(); // an app account without Steam linked; never fall back to a cookie
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        return Optional.ofNullable((String) session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID));
    }

    /** The account behind the request: a native app's bearer token, or the web session. */
    public static Optional<UUID> accountId(HttpServletRequest request) {
        Object fromBearer = request.getAttribute(SessionAttributes.BEARER_ACCOUNT_ID);
        if (fromBearer instanceof UUID accountId) {
            return Optional.of(accountId);
        }
        if (isBearerRequest(request)) {
            return Optional.empty();
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        return parseAccountId(session.getAttribute(SessionAttributes.ACCOUNT_ID));
    }

    /** True when the caller was identified by a bearer token rather than a cookie session. */
    public static boolean isBearerRequest(HttpServletRequest request) {
        return request.getAttribute(SessionAttributes.BEARER_ACCOUNT_ID) != null
                || request.getAttribute(SessionAttributes.BEARER_STEAM_ID) != null;
    }

    public static Optional<UUID> parseAccountId(Object value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value.toString()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Extracts the token from an {@code Authorization: Bearer <token>} header, or null. */
    public static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return null;
        }
        String token = header.substring(7).trim();
        return token.isEmpty() ? null : token;
    }
}
