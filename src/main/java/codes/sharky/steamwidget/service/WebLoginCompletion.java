package codes.sharky.steamwidget.service;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.util.UUID;

import static codes.sharky.steamwidget.controller.SteamOpenIDController.ALLOWED_NEXT_PAGES;

/**
 * Finishes a plain web login, whichever provider proved the identity: signs the browser in, sets the
 * Steam ID convenience cookie, claims the profile page when the login started from "Claim this page",
 * and sends the browser on to where it was headed.
 */
@Component
public class WebLoginCompletion {

    private final WebSignIn webSignIn;
    private final ProfileService profileService;

    public WebLoginCompletion(WebSignIn webSignIn, ProfileService profileService) {
        this.webSignIn = webSignIn;
        this.profileService = profileService;
    }

    /** {@code steamId} is null for an account without a linked Steam account. */
    public void complete(HttpServletRequest request, HttpServletResponse response, UUID accountId, String steamId, String baseUrl) {
        if (steamId != null) {
            Cookie steamIdCookie = new Cookie("steamId", steamId);
            steamIdCookie.setPath("/");
            steamIdCookie.setMaxAge(60 * 60 * 24 * 7); // 7 days — convenience pre-fill, GDPR-minimal
            steamIdCookie.setSecure(request.isSecure());
            steamIdCookie.setAttribute("SameSite", "Lax");
            response.addCookie(steamIdCookie);
        }

        webSignIn.signIn(request, response, accountId, steamId);
        HttpSession session = request.getSession(true);

        Object claimReturnTo = session.getAttribute(SessionAttributes.CLAIM_RETURN_TO);
        session.removeAttribute(SessionAttributes.CLAIM_RETURN_TO);
        String returnTo = claimReturnTo == null ? null : claimReturnTo.toString();

        if (returnTo != null) {
            if (steamId != null && returnTo.equals("/u/" + steamId)) {
                profileService.claimProfile(steamId);
            }
            redirect(response, baseUrl + returnTo);
            return;
        }

        Object loginNext = session.getAttribute(SessionAttributes.LOGIN_NEXT);
        session.removeAttribute(SessionAttributes.LOGIN_NEXT);
        if (loginNext != null && ALLOWED_NEXT_PAGES.contains(loginNext.toString())) {
            redirect(response, baseUrl + loginNext);
            return;
        }

        redirect(response, steamId == null ? baseUrl + "/account.html" : baseUrl + "/?steamId=" + steamId);
    }

    private static void redirect(HttpServletResponse response, String location) {
        response.setHeader("Location", location);
        response.setStatus(302);
    }
}
