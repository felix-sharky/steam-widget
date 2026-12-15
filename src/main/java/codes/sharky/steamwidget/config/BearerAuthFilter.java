package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Identifies native-app callers by their bearer token: an account token first, then a token from
 * before accounts existed (which is attached to its Steam ID's account on the fly). An invalid or
 * missing token never blocks the request: the caller is simply anonymous, exactly like a visitor
 * without a session.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 10)
public class BearerAuthFilter extends OncePerRequestFilter {

    private final AppAuthService appAuthService;
    private final AccountTokenService accountTokenService;
    private final AccountService accountService;

    public BearerAuthFilter(AppAuthService appAuthService, AccountTokenService accountTokenService, AccountService accountService) {
        this.appAuthService = appAuthService;
        this.accountTokenService = accountTokenService;
        this.accountService = accountService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = RequestIdentity.bearerToken(request);
        if (token != null) {
            identify(request, token);
        }
        chain.doFilter(request, response);
    }

    private void identify(HttpServletRequest request, String token) {
        Optional<AccountToken> accountToken = accountTokenService.resolve(AccountToken.Kind.APP, token);
        if (accountToken.isPresent()) {
            request.setAttribute(SessionAttributes.BEARER_ACCOUNT_ID, accountToken.get().getAccountId());
            request.setAttribute(SessionAttributes.BEARER_TOKEN_ID, accountToken.get().getId());
            accountService.steamIdOf(accountToken.get().getAccountId())
                    .ifPresent(steamId -> request.setAttribute(SessionAttributes.BEARER_STEAM_ID, steamId));
            return;
        }
        appAuthService.resolve(token).ifPresent(steamId -> {
            request.setAttribute(SessionAttributes.BEARER_STEAM_ID, steamId);
            request.setAttribute(SessionAttributes.BEARER_ACCOUNT_ID, accountService.findOrCreateForSteam(steamId).getId());
        });
    }
}
