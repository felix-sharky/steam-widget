package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BearerAuthFilterTests {

    private static final String STEAM_ID = "76561198000000001";

    private final AppAuthService appAuthService = mock(AppAuthService.class);
    private final BearerAuthFilter filter = new BearerAuthFilter(appAuthService);

    @Test
    void validBearer_setsRequestIdentity() throws Exception {
        when(appAuthService.resolve("tok")).thenReturn(Optional.of(STEAM_ID));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertEquals(Optional.of(STEAM_ID), RequestIdentity.steamId(request));
        verify(chain).doFilter(org.mockito.ArgumentMatchers.eq(request), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void invalidBearer_leavesRequestAnonymous_andContinues() throws Exception {
        when(appAuthService.resolve("bad")).thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer bad");

        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        assertTrue(RequestIdentity.steamId(request).isEmpty());
    }

    @Test
    void sessionIdentity_isUsedWhenNoBearer() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession(true).setAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID, STEAM_ID);

        assertEquals(Optional.of(STEAM_ID), RequestIdentity.steamId(request));
    }
}
