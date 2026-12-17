package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.model.AccessDecision;
import codes.sharky.steamwidget.service.ProfileAccessService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.RequestIdentity;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Applies a profile's audience setting (public / friends / private) to the stats APIs that serve
 * its data (tracking, online status, profile metrics - which also feed Playing Stats and Wrapped).
 * Answers 403 {@code profile_not_public}. The widget image and the profile status endpoints are
 * deliberately not covered.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 5) // after BearerAuthFilter, so app tokens identify the visitor
public class ProfileAccessFilter extends OncePerRequestFilter {

    private final ProfileAccessService accessService;
    private final ProfileService profileService;

    public ProfileAccessFilter(ProfileAccessService accessService, ProfileService profileService) {
        this.accessService = accessService;
        this.profileService = profileService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return !(uri.startsWith("/api/tracking/") || uri.startsWith("/api/metrics/profile/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String ownerId = request.getParameter("steamid");
        if (ownerId == null) {
            ownerId = request.getParameter("steam64id");
        }
        if (ownerId == null || ownerId.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        AccessDecision decision = accessService.decide(ownerId.trim(), RequestIdentity.steamId(request));
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"error\":\"profile_not_public\",\"visibility\":\""
                + profileService.getPageAudience(ownerId.trim()).name() + "\",\"reason\":\"" + decision.name() + "\"}");
    }
}
