package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.SteamOpenID;
import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.WebSignIn;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

/**
 * Controller handling Steam OpenID login and callback flows.
 * Builds redirect URLs based on the incoming request, establishes a server-side session on
 * success, persists the Steam ID in a convenience cookie, and claims a profile page when the
 * login was initiated from that page's "Claim this page" link.
 */
@Controller
public class SteamOpenIDController {

    private final SteamOpenID steamOpenID;
    private final ProfileService profileService;
    private final AppAuthService appAuthService;

    /** Deep links the native apps may be sent back to; anything else is refused. */
    private static final Set<String> ALLOWED_APP_REDIRECTS = Set.of("steamwidget://auth");

    /** Pages a plain web login may return to via {@code next}; anything else is ignored. */
    static final Set<String> ALLOWED_NEXT_PAGES = Set.of("/account.html", "/playing-stats.html", "/wrapped.html");

    private final AccountService accountService;
    private final WebSignIn webSignIn;

    public SteamOpenIDController(SteamOpenID steamOpenID, ProfileService profileService, AppAuthService appAuthService,
                                 AccountService accountService, WebSignIn webSignIn) {
        this.steamOpenID = steamOpenID;
        this.profileService = profileService;
        this.appAuthService = appAuthService;
        this.accountService = accountService;
        this.webSignIn = webSignIn;
    }

    /**
     * Initiates Steam OpenID login by redirecting the user to Steam's login page. If a
     * {@code returnTo} is provided (e.g. from a profile page's "Claim this page" link), it's
     * stashed in the session so the callback can redirect back there and claim the page.
     */
    @GetMapping("/steam/login")
    public void loginRedirect(@RequestParam(required = false) String returnTo,
                               @RequestParam(required = false) String next,
                               @RequestParam(required = false) String app,
                               @RequestParam(required = false) String redirect,
                               HttpServletRequest request, HttpServletResponse httpServletResponse) throws IOException {
        if (app != null) {
            // Native app login: the result goes back through an allow-listed deep link, never to an arbitrary URL.
            if (redirect == null || !ALLOWED_APP_REDIRECTS.contains(redirect)) {
                httpServletResponse.sendError(HttpServletResponse.SC_BAD_REQUEST, "redirect not allowed");
                return;
            }
            request.getSession(true).setAttribute(SessionAttributes.APP_LOGIN_REDIRECT, redirect);
        }

        String baseUrl = ServletUriComponentsBuilder.fromRequestUri(request)
                .replacePath(null)
                .build()
                .toUriString();

        if (returnTo != null && returnTo.matches("/u/\\d{17}")) {
            request.getSession(true).setAttribute(SessionAttributes.CLAIM_RETURN_TO, returnTo);
        }

        if (next != null && ALLOWED_NEXT_PAGES.contains(next)) {
            request.getSession(true).setAttribute(SessionAttributes.LOGIN_NEXT, next);
        }

        httpServletResponse.setHeader("Location", steamOpenID.login(baseUrl + "/steam/login/callback"));
        httpServletResponse.setStatus(302);
    }

    /**
     * Handles the Steam OpenID callback. On success: establishes a real session identifying the
     * authenticated Steam ID (used to authorize claim/settings/un-claim actions — never the
     * convenience cookie below), sets the convenience cookie as before, and if the login was
     * initiated with a {@code returnTo} targeting the authenticated Steam ID's own profile page,
     * claims that page and redirects there. Otherwise redirects to the base URL as before.
     */
    @GetMapping("/steam/login/callback")
    public void loginCallback(@RequestParam Map<String, String> allParams, HttpServletRequest request, HttpServletResponse httpServletResponse) {
        String baseUrl = ServletUriComponentsBuilder.fromRequestUri(request)
                .replacePath(null)
                .build()
                .toUriString();

        String steamId64 = steamOpenID.verify(request.getRequestURL().toString(), request.getParameterMap());

        HttpSession pending = request.getSession(false);
        Object appRedirect = pending == null ? null : pending.getAttribute(SessionAttributes.APP_LOGIN_REDIRECT);
        if (appRedirect != null) {
            // Native app login: hand back a one-time code instead of establishing a cookie session.
            pending.removeAttribute(SessionAttributes.APP_LOGIN_REDIRECT);
            String target = appRedirect.toString();
            httpServletResponse.setHeader("Location", steamId64 == null
                    ? target + "?error=login_failed"
                    : target + "?code=" + appAuthService.issueCode(steamId64));
            httpServletResponse.setStatus(302);
            return;
        }

        if (steamId64 == null) {
            httpServletResponse.setHeader("Location", baseUrl);
            httpServletResponse.setStatus(302);
            return;
        }

        Cookie steamIdCookie = new Cookie("steamId", steamId64);
        steamIdCookie.setPath("/");
        steamIdCookie.setMaxAge(60 * 60 * 24 * 7); // 7 days — convenience pre-fill, GDPR-minimal
        steamIdCookie.setSecure(request.isSecure());
        steamIdCookie.setAttribute("SameSite", "Lax");
        httpServletResponse.addCookie(steamIdCookie);

        Account account = accountService.signInWithSteam(steamId64);
        webSignIn.signIn(request, httpServletResponse, account.getId(), steamId64);
        HttpSession session = request.getSession(true);

        Object claimReturnTo = session.getAttribute(SessionAttributes.CLAIM_RETURN_TO);
        session.removeAttribute(SessionAttributes.CLAIM_RETURN_TO);
        String returnTo = claimReturnTo == null ? null : claimReturnTo.toString();

        if (returnTo != null) {
            if (returnTo.equals("/u/" + steamId64)) {
                profileService.claimProfile(steamId64);
            }
            httpServletResponse.setHeader("Location", baseUrl + returnTo);
            httpServletResponse.setStatus(302);
            return;
        }

        Object loginNext = session.getAttribute(SessionAttributes.LOGIN_NEXT);
        session.removeAttribute(SessionAttributes.LOGIN_NEXT);
        if (loginNext != null && ALLOWED_NEXT_PAGES.contains(loginNext.toString())) {
            httpServletResponse.setHeader("Location", baseUrl + loginNext);
            httpServletResponse.setStatus(302);
            return;
        }

        httpServletResponse.setHeader("Location", baseUrl + "/?steamId=" + steamId64);
        httpServletResponse.setStatus(302);
    }

    /**
     * Logs out: invalidates the claim/settings session (the convenience cookie is left alone —
     * it was never used for authorization) and redirects home.
     */
    @GetMapping("/steam/logout")
    public void logout(HttpServletRequest request, HttpServletResponse httpServletResponse) {
        // Also revokes the remember-me cookie, so the account stays signed out.
        webSignIn.signOut(request, httpServletResponse);

        String baseUrl = ServletUriComponentsBuilder.fromRequestUri(request)
                .replacePath(null)
                .build()
                .toUriString();

        httpServletResponse.setHeader("Location", baseUrl + "/");
        httpServletResponse.setStatus(302);
    }

}
