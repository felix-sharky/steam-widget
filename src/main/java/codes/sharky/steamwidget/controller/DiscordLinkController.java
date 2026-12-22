package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.DiscordOAuth;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.OAuthState;
import codes.sharky.steamwidget.service.SessionAttributes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

@Controller
public class DiscordLinkController {

    private final DiscordOAuth discord;
    private final AccountService accountService;
    private final AccountTokenService tokens;

    public DiscordLinkController(DiscordOAuth discord, AccountService accountService, AccountTokenService tokens) {
        this.discord = discord;
        this.accountService = accountService;
        this.tokens = tokens;
    }

    @GetMapping("/discord/link")
    public void link(@RequestParam(required = false) String ticket, @RequestParam(required = false) String redirect,
                     HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!discord.enabled()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String baseUrl = baseUrl(request);
        UUID accountId;
        String appRedirect = null;
        if (ticket != null) {
            if (redirect == null || !AccountController.ALLOWED_LINK_REDIRECTS.contains(redirect)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "redirect not allowed");
                return;
            }
            Optional<UUID> fromTicket = tokens.consumeLinkTicket(ticket);
            if (fromTicket.isEmpty()) {
                redirect(response, redirect + "?status=failed");
                return;
            }
            accountId = fromTicket.get();
            appRedirect = redirect;
        } else {
            Optional<UUID> signedIn = RequestIdentity.accountId(request);
            if (signedIn.isEmpty()) {
                redirect(response, baseUrl + "/discord/login?next=/account.html");
                return;
            }
            accountId = signedIn.get();
        }

        HttpSession session = request.getSession(true);
        session.setAttribute(SessionAttributes.LINK_ACCOUNT_ID, accountId.toString());
        if (appRedirect != null) {
            session.setAttribute(SessionAttributes.LINK_APP_REDIRECT, appRedirect);
        } else {
            session.removeAttribute(SessionAttributes.LINK_APP_REDIRECT);
        }
        String state = OAuthState.newState();
        session.setAttribute(SessionAttributes.DISCORD_LINK_STATE, state);
        redirect(response, discord.authorizeUrl(baseUrl + "/discord/link/callback", state, false));
    }

    @GetMapping("/discord/link/callback")
    public void callback(@RequestParam(required = false) String code,
                         @RequestParam(required = false) String state,
                         @RequestParam(required = false) String error,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!discord.enabled()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        HttpSession session = request.getSession(false);
        Optional<UUID> accountId = Optional.empty();
        Object expected = null;
        String target = null;
        if (session != null) {
            accountId = RequestIdentity.parseAccountId(session.getAttribute(SessionAttributes.LINK_ACCOUNT_ID));
            expected = session.getAttribute(SessionAttributes.DISCORD_LINK_STATE);
            Object appRedirect = session.getAttribute(SessionAttributes.LINK_APP_REDIRECT);
            target = appRedirect == null ? null : appRedirect.toString();
            session.removeAttribute(SessionAttributes.LINK_ACCOUNT_ID);
            session.removeAttribute(SessionAttributes.LINK_APP_REDIRECT);
            session.removeAttribute(SessionAttributes.DISCORD_LINK_STATE);
        }
        if (accountId.isEmpty() || expected == null || state == null || error != null || code == null
                || !OAuthState.matches(expected, state)) {
            finish(request, response, target, "failed");
            return;
        }

        Optional<DiscordOAuth.DiscordUser> user = discord.fetchUser(code, baseUrl(request) + "/discord/link/callback", false);
        if (user.isEmpty()) {
            finish(request, response, target, "failed");
            return;
        }
        String status = switch (accountService.linkDiscord(accountId.get(), user.get().id())) {
            case LINKED, MERGED, ALREADY_LINKED -> "linked";
            case CONFLICT -> "conflict";
        };
        finish(request, response, target, status);
    }

    private void finish(HttpServletRequest request, HttpServletResponse response, String appRedirect, String status) {
        if (appRedirect != null) {
            redirect(response, appRedirect + "?status=" + status);
        } else {
            redirect(response, baseUrl(request) + "/account.html?link=discord_" + status);
        }
    }

    private static void redirect(HttpServletResponse response, String location) {
        response.setHeader("Location", location);
        response.setStatus(302);
    }

    private static String baseUrl(HttpServletRequest request) {
        return ServletUriComponentsBuilder.fromRequestUri(request).replacePath(null).replaceQuery(null).build().toUriString();
    }
}
