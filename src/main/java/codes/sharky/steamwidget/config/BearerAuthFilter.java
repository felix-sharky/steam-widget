package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Identifies native-app callers by their bearer token. An invalid or missing token never blocks
 * the request: the caller is simply anonymous, exactly like a visitor without a session.
 */
@Component
public class BearerAuthFilter extends OncePerRequestFilter {

    private final AppAuthService appAuthService;

    public BearerAuthFilter(AppAuthService appAuthService) {
        this.appAuthService = appAuthService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = RequestIdentity.bearerToken(request);
        if (token != null) {
            appAuthService.resolve(token).ifPresent(steamId -> request.setAttribute(SessionAttributes.BEARER_STEAM_ID, steamId));
        }
        chain.doFilter(request, response);
    }
}
