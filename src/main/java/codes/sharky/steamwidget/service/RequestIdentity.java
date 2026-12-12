package codes.sharky.steamwidget.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.Optional;

/** Resolves who made a request: a native app's bearer token, or the cookie session of the web. */
public final class RequestIdentity {

    private RequestIdentity() {
    }

    public static Optional<String> steamId(HttpServletRequest request) {
        Object fromBearer = request.getAttribute(SessionAttributes.BEARER_STEAM_ID);
        if (fromBearer instanceof String steamId) {
            return Optional.of(steamId);
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        return Optional.ofNullable((String) session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID));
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
