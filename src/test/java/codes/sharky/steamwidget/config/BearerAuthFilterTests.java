package codes.sharky.steamwidget.config;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BearerAuthFilterTests {

    private static final String STEAM_ID = "76561198000000001";

    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final AppAuthService appAuthService = mock(AppAuthService.class);
    private final AccountTokenService accountTokenService = mock(AccountTokenService.class);
    private final AccountService accountService = mock(AccountService.class);
    private final BearerAuthFilter filter = new BearerAuthFilter(appAuthService, accountTokenService, accountService);

    @org.junit.jupiter.api.BeforeEach
    void noAccountTokensByDefault() {
        when(accountTokenService.resolve(any(), anyString())).thenReturn(Optional.empty());
    }

    @Test
    void accountToken_setsAccountAndSteamIdentity() throws Exception {
        AccountToken token = new AccountToken(ACCOUNT_ID, AccountToken.Kind.APP, "h", null, Instant.EPOCH, Instant.MAX);
        token.setId(3L);
        when(accountTokenService.resolve(AccountToken.Kind.APP, "acct")).thenReturn(Optional.of(token));
        when(accountService.steamIdOf(ACCOUNT_ID)).thenReturn(Optional.of(STEAM_ID));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer acct");

        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        assertEquals(Optional.of(ACCOUNT_ID), RequestIdentity.accountId(request));
        assertEquals(Optional.of(STEAM_ID), RequestIdentity.steamId(request));
    }

    @Test
    void accountToken_withoutSteam_hasAccountButNoSteamId() throws Exception {
        AccountToken token = new AccountToken(ACCOUNT_ID, AccountToken.Kind.APP, "h", null, Instant.EPOCH, Instant.MAX);
        when(accountTokenService.resolve(AccountToken.Kind.APP, "acct")).thenReturn(Optional.of(token));
        when(accountService.steamIdOf(ACCOUNT_ID)).thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer acct");
        request.getSession(true).setAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID, "76561198000000099");

        filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

        assertEquals(Optional.of(ACCOUNT_ID), RequestIdentity.accountId(request));
        assertTrue(RequestIdentity.steamId(request).isEmpty());
    }

    @Test
    void validBearer_setsRequestIdentity() throws Exception {
        when(appAuthService.resolve("tok")).thenReturn(Optional.of(STEAM_ID));
        when(accountService.findOrCreateForSteam(STEAM_ID)).thenReturn(new Account(ACCOUNT_ID, null, Instant.EPOCH));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertEquals(Optional.of(STEAM_ID), RequestIdentity.steamId(request));
        assertEquals(Optional.of(ACCOUNT_ID), RequestIdentity.accountId(request));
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
