package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.SteamOpenID;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.RequestIdentity;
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

/**
 * Links a Steam account to the signed-in account with one Steam OpenID round trip. The web uses
 * its session; the app first gets a single-use ticket from {@code POST /api/account/steam/link-ticket}
 * and opens the returned URL, and is sent back to its deep link with {@code status=linked},
 * {@code conflict} or {@code failed}.
 */
@Controller
public class SteamLinkController {

    private final SteamOpenID steamOpenID;
    private final AccountService accountService;
    private final AccountTokenService tokens;

    public SteamLinkController(SteamOpenID steamOpenID, AccountService accountService, AccountTokenService tokens) {
        this.steamOpenID = steamOpenID;
        this.accountService = accountService;
        this.tokens = tokens;
    }

    @GetMapping("/steam/link")
    public void link(@RequestParam(required = false) String ticket, @RequestParam(required = false) String redirect,
                     HttpServletRequest request, HttpServletResponse response) throws IOException {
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
                redirect(response, baseUrl + "/steam/login?next=/account.html");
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
        String steamUrl = steamOpenID.login(baseUrl + "/steam/link/callback");
        if (steamUrl == null) {
            finish(request, response, appRedirect, "failed");
            return;
        }
        redirect(response, steamUrl);
    }

    @GetMapping("/steam/link/callback")
    public void callback(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        Optional<UUID> accountId = session == null ? Optional.empty()
                : RequestIdentity.parseAccountId(session.getAttribute(SessionAttributes.LINK_ACCOUNT_ID));
        Object appRedirect = session == null ? null : session.getAttribute(SessionAttributes.LINK_APP_REDIRECT);
        if (session != null) {
            session.removeAttribute(SessionAttributes.LINK_ACCOUNT_ID);
            session.removeAttribute(SessionAttributes.LINK_APP_REDIRECT);
        }
        String target = appRedirect == null ? null : appRedirect.toString();
        if (accountId.isEmpty()) {
            finish(request, response, target, "failed");
            return;
        }

        String steamId64 = steamOpenID.verify(request.getRequestURL().toString(), request.getParameterMap());
        if (steamId64 == null) {
            finish(request, response, target, "failed");
            return;
        }

        String status = switch (accountService.linkSteam(accountId.get(), steamId64)) {
            case LINKED, MERGED, ALREADY_LINKED -> "linked";
            case CONFLICT -> "conflict";
        };
        if (target == null && "linked".equals(status)
                && accountId.get().toString().equals(session.getAttribute(SessionAttributes.ACCOUNT_ID))) {
            session.setAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID, steamId64);
        }
        finish(request, response, target, status);
    }

    private void finish(HttpServletRequest request, HttpServletResponse response, String appRedirect, String status) {
        if (appRedirect != null) {
            redirect(response, appRedirect + "?status=" + status);
        } else {
            redirect(response, baseUrl(request) + "/account.html?link=" + status);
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
