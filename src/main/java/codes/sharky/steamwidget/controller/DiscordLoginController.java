package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.DiscordOAuth;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.OAuthState;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.WebLoginCompletion;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.util.Optional;

/**
 * Sign in with Discord. The Steam ID comes from the user's verified Steam connection in Discord.
 * Mirrors the Steam login: the same {@code returnTo}, {@code next}, {@code app} and {@code redirect}
 * parameters with the same allow-lists, and the same one-time code for the native apps.
 */
@Controller
public class DiscordLoginController {

    private final DiscordOAuth discord;
    private final AccountService accountService;
    private final AppAuthService appAuthService;
    private final WebLoginCompletion completion;

    public DiscordLoginController(DiscordOAuth discord, AccountService accountService, AppAuthService appAuthService,
                                  WebLoginCompletion completion) {
        this.discord = discord;
        this.accountService = accountService;
        this.appAuthService = appAuthService;
        this.completion = completion;
    }

    @GetMapping("/discord/login")
    public void login(@RequestParam(required = false) String returnTo,
                      @RequestParam(required = false) String next,
                      @RequestParam(required = false) String app,
                      @RequestParam(required = false) String redirect,
                      HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!discord.enabled()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (app != null && (redirect == null || !SteamOpenIDController.ALLOWED_APP_REDIRECTS.contains(redirect))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "redirect not allowed");
            return;
        }
        HttpSession session = request.getSession(true);
        if (app != null) {
            session.setAttribute(SessionAttributes.APP_LOGIN_REDIRECT, redirect);
        } else {
            // A web login must not turn into an app login because an earlier app attempt was abandoned.
            session.removeAttribute(SessionAttributes.APP_LOGIN_REDIRECT);
        }
        if (returnTo != null && returnTo.matches("/u/\\d{17}")) {
            session.setAttribute(SessionAttributes.CLAIM_RETURN_TO, returnTo);
        }
        if (next != null && SteamOpenIDController.ALLOWED_NEXT_PAGES.contains(next)) {
            session.setAttribute(SessionAttributes.LOGIN_NEXT, next);
        }
        String state = OAuthState.newState();
        session.setAttribute(SessionAttributes.DISCORD_LOGIN_STATE, state);
        found(response, discord.authorizeUrl(baseUrl(request) + "/discord/login/callback", state, true));
    }

    @GetMapping("/discord/login/callback")
    public void callback(@RequestParam(required = false) String code,
                         @RequestParam(required = false) String state,
                         @RequestParam(required = false) String error,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!discord.enabled()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String baseUrl = baseUrl(request);
        HttpSession session = request.getSession(false);
        Object expected = null;
        String appRedirect = null;
        if (session != null) {
            expected = session.getAttribute(SessionAttributes.DISCORD_LOGIN_STATE);
            session.removeAttribute(SessionAttributes.DISCORD_LOGIN_STATE);
            Object app = session.getAttribute(SessionAttributes.APP_LOGIN_REDIRECT);
            session.removeAttribute(SessionAttributes.APP_LOGIN_REDIRECT);
            appRedirect = app == null ? null : app.toString();
        }
        if (expected == null || state == null || error != null || code == null
                || !OAuthState.matches(expected, state)) {
            fail(session, response, baseUrl, appRedirect, "failed");
            return;
        }

        Optional<DiscordOAuth.DiscordUser> user = discord.fetchUser(code, baseUrl + "/discord/login/callback", true);
        if (user.isEmpty()) {
            fail(session, response, baseUrl, appRedirect, "failed");
            return;
        }
        AccountService.DiscordLogin login = accountService.signInWithDiscord(
                user.get().id(), user.get().displayName(), user.get().steamId().orElse(null));
        switch (login.result()) {
            case NO_STEAM -> fail(session, response, baseUrl, appRedirect, "discord_no_steam");
            case CONFLICT -> fail(session, response, baseUrl, appRedirect, "failed");
            case SIGNED_IN -> {
                if (appRedirect != null) {
                    // Native app login: hand back a one-time code (it is keyed by Steam ID, so Steam is required).
                    found(response, login.steamId() == null
                            ? appRedirect + "?error=login_failed"
                            : appRedirect + "?code=" + appAuthService.issueCode(login.steamId()));
                } else {
                    completion.complete(request, response, login.account().getId(), login.steamId(), baseUrl);
                }
            }
        }
    }

    private static void fail(HttpSession session, HttpServletResponse response, String baseUrl, String appRedirect, String reason) {
        if (session != null) {
            session.removeAttribute(SessionAttributes.CLAIM_RETURN_TO);
            session.removeAttribute(SessionAttributes.LOGIN_NEXT);
        }
        found(response, appRedirect != null ? appRedirect + "?error=login_failed" : baseUrl + "/?login=" + reason);
    }

    private static void found(HttpServletResponse response, String location) {
        response.setHeader("Location", location);
        response.setStatus(HttpServletResponse.SC_FOUND);
    }

    private static String baseUrl(HttpServletRequest request) {
        return ServletUriComponentsBuilder.fromRequestUri(request).replacePath(null).replaceQuery(null).build().toUriString();
    }
}
