package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.WebSignIn;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Keeps web sessions in step with accounts:
 * <ul>
 *     <li>a session from before accounts existed (Steam ID only) gets its account attached;</li>
 *     <li>a signed-in session picks up Steam link and unlink changes made elsewhere, and ends if
 *     the account was deleted;</li>
 *     <li>with no signed-in session, a valid {@code sw_remember} cookie starts a new one and is
 *     rotated.</li>
 * </ul>
 * Static assets and bearer (app) requests are left alone, and anonymous visitors never get a
 * session created for them.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class WebAccountFilter extends OncePerRequestFilter {

    private static final Pattern STATIC_ASSET = Pattern.compile(
            ".*\\.(css|js|png|svg|jpg|jpeg|gif|webp|ico|woff2?|ttf|otf|webmanifest|txt|xml|map|mp3|mp4)$");

    private final AccountService accountService;
    private final AccountTokenService tokens;
    private final WebSignIn webSignIn;

    public WebAccountFilter(AccountService accountService, AccountTokenService tokens, WebSignIn webSignIn) {
        this.accountService = accountService;
        this.tokens = tokens;
        this.webSignIn = webSignIn;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return STATIC_ASSET.matcher(request.getRequestURI()).matches();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!RequestIdentity.isBearerRequest(request)) {
            syncSession(request, response);
        }
        chain.doFilter(request, response);
    }

    private void syncSession(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Optional<UUID> accountId = RequestIdentity.parseAccountId(session.getAttribute(SessionAttributes.ACCOUNT_ID));
            if (accountId.isPresent()) {
                refresh(session, accountId.get());
                return;
            }
            Object steamId = session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID);
            if (steamId != null) {
                // Signed in with Steam before accounts existed.
                session.setAttribute(SessionAttributes.ACCOUNT_ID, accountService.findOrCreateForSteam(steamId.toString()).getId().toString());
                return;
            }
        }
        webSignIn.rememberSecret(request).ifPresent(secret -> restore(request, response, secret));
    }

    private void refresh(HttpSession session, UUID accountId) {
        if (accountService.find(accountId).isEmpty()) {
            session.invalidate();
            return;
        }
        Optional<String> steamId = accountService.steamIdOf(accountId);
        if (steamId.isPresent()) {
            session.setAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID, steamId.get());
        } else {
            session.removeAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID);
        }
    }

    private void restore(HttpServletRequest request, HttpServletResponse response, String secret) {
        Optional<AccountToken> token = tokens.resolve(AccountToken.Kind.WEB, secret);
        if (token.isEmpty() || accountService.find(token.get().getAccountId()).isEmpty()) {
            webSignIn.signOut(request, response);
            return;
        }
        tokens.revoke(token.get());
        UUID accountId = token.get().getAccountId();
        webSignIn.signIn(request, response, accountId, accountService.steamIdOf(accountId).orElse(null));
    }
}
