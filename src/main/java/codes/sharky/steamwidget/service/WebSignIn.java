package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.AccountToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;

/**
 * Signs a browser in and out of an account: the server-side session plus the {@code sw_remember}
 * cookie that brings the session back after it timed out.
 */
@Component
public class WebSignIn {

    public static final String REMEMBER_COOKIE = "sw_remember";

    private final AccountTokenService tokens;

    public WebSignIn(AccountTokenService tokens) {
        this.tokens = tokens;
    }

    /**
     * Starts a fresh session for the account and issues a new remember-me cookie. A token this browser already
     * holds is revoked first, so signing in again replaces the device entry instead of adding a second one.
     */
    public void signIn(HttpServletRequest request, HttpServletResponse response, UUID accountId, String steamId) {
        rememberSecret(request).ifPresent(secret -> tokens.revokeSecret(AccountToken.Kind.WEB, secret));
        HttpSession session = request.getSession(true);
        request.changeSessionId();
        session.setAttribute(SessionAttributes.ACCOUNT_ID, accountId.toString());
        if (steamId != null) {
            session.setAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID, steamId);
        } else {
            session.removeAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID);
        }
        AccountTokenService.Issued remember = tokens.issue(accountId, AccountToken.Kind.WEB, browserLabel(request));
        session.setAttribute(SessionAttributes.WEB_TOKEN_ID, remember.token().getId());
        writeCookie(request, response, remember.secret(), (int) AccountTokenService.SIGN_IN_TTL.toSeconds());
    }

    /** Ends the session and revokes the remember-me token behind it. */
    public void signOut(HttpServletRequest request, HttpServletResponse response) {
        rememberSecret(request).ifPresent(secret -> tokens.revokeSecret(AccountToken.Kind.WEB, secret));
        clearCookie(request, response);
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    public Optional<String> rememberSecret(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(c -> REMEMBER_COOKIE.equals(c.getName()))
                .map(Cookie::getValue)
                .filter(v -> v != null && !v.isBlank())
                .findFirst();
    }

    void writeCookie(HttpServletRequest request, HttpServletResponse response, String value, int maxAgeSeconds) {
        Cookie cookie = new Cookie(REMEMBER_COOKIE, value);
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setMaxAge(maxAgeSeconds);
        cookie.setAttribute("SameSite", "Lax");
        response.addCookie(cookie);
    }

    void clearCookie(HttpServletRequest request, HttpServletResponse response) {
        writeCookie(request, response, "", 0);
    }

    static String browserLabel(HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        if (agent == null) {
            return "Web browser";
        }
        String browser = agent.contains("Edg/") ? "Edge"
                : agent.contains("Firefox/") ? "Firefox"
                : agent.contains("Chrome/") ? "Chrome"
                : agent.contains("Safari/") ? "Safari"
                : "Web browser";
        String os = agent.contains("iPhone") || agent.contains("iPad") ? "iOS"
                : agent.contains("Android") ? "Android"
                : agent.contains("Mac OS X") ? "macOS"
                : agent.contains("Windows") ? "Windows"
                : agent.contains("Linux") ? "Linux"
                : null;
        return os == null ? browser : browser + " on " + os;
    }
}
