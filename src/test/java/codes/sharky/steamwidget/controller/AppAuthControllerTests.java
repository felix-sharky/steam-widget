package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.SteamOpenID;
import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.WebLoginCompletion;
import codes.sharky.steamwidget.service.WebSignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AppAuthControllerTests {

    private static final String STEAM_ID = "76561198000000001";

    private SteamOpenID steamOpenID;
    private ProfileService profileService;
    private AppAuthService appAuthService;
    private AccountService accountService;
    private AccountTokenService accountTokenService;
    private WebSignIn webSignIn;
    private MockMvc mockMvc;

    private final Account account = new Account(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Felix", Instant.EPOCH);

    @BeforeEach
    void setUp() {
        steamOpenID = mock(SteamOpenID.class);
        profileService = mock(ProfileService.class);
        appAuthService = mock(AppAuthService.class);
        accountService = mock(AccountService.class);
        accountTokenService = mock(AccountTokenService.class);
        webSignIn = mock(WebSignIn.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new SteamOpenIDController(steamOpenID, appAuthService, accountService, webSignIn, new WebLoginCompletion(webSignIn, profileService)),
                new AppAuthController(appAuthService, accountService, accountTokenService)).build();
    }

    private AccountTokenService.Issued issued(String secret) {
        AccountToken token = new AccountToken(account.getId(), AccountToken.Kind.APP, "hash", "Phone",
                Instant.parse("2026-12-12T10:00:00Z"), Instant.parse("2027-03-12T10:00:00Z"));
        token.setId(7L);
        return new AccountTokenService.Issued(secret, token);
    }

    @Test
    void login_rejectsNonAllowlistedRedirect() throws Exception {
        mockMvc.perform(get("/steam/login").param("app", "1").param("redirect", "https://evil.example/cb"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(steamOpenID);
    }

    @Test
    void login_withAppRedirect_sendsUserToSteam() throws Exception {
        when(steamOpenID.login(anyString())).thenReturn("https://steamcommunity.com/openid/login?x=1");

        mockMvc.perform(get("/steam/login").param("app", "1").param("redirect", "steamwidget://auth"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://steamcommunity.com/openid/login?x=1"));
    }

    @Test
    void callback_forAppLogin_redirectsToDeepLinkWithCode_andCreatesNoCookieSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionAttributes.APP_LOGIN_REDIRECT, "steamwidget://auth");
        when(steamOpenID.verify(anyString(), anyMap())).thenReturn(STEAM_ID);
        when(appAuthService.issueCode(STEAM_ID)).thenReturn("one-time-code");

        mockMvc.perform(get("/steam/login/callback").session(session))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "steamwidget://auth?code=one-time-code"));

        org.junit.jupiter.api.Assertions.assertNull(session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID));
    }

    @Test
    void callback_forAppLogin_whenSteamVerificationFails_redirectsWithError() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionAttributes.APP_LOGIN_REDIRECT, "steamwidget://auth");
        when(steamOpenID.verify(anyString(), anyMap())).thenReturn(null);

        mockMvc.perform(get("/steam/login/callback").session(session))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "steamwidget://auth?error=login_failed"));
    }

    @Test
    void exchange_returnsAccountToken() throws Exception {
        when(appAuthService.consumeCode("abc")).thenReturn(Optional.of(STEAM_ID));
        when(accountService.signInWithSteam(STEAM_ID)).thenReturn(account);
        when(accountTokenService.issue(eq(account.getId()), eq(AccountToken.Kind.APP), any())).thenReturn(issued("tok"));

        mockMvc.perform(post("/api/session/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"abc\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("tok"))
                .andExpect(jsonPath("$.steamId").value(STEAM_ID))
                .andExpect(jsonPath("$.expiresAt").value("2027-03-12T10:00:00Z"))
                .andExpect(jsonPath("$.accountId").value(account.getId().toString()));
    }

    @Test
    void upgrade_swapsLegacyTokenForAccountToken() throws Exception {
        when(appAuthService.resolve("old")).thenReturn(Optional.of(STEAM_ID));
        when(accountService.findOrCreateForSteam(STEAM_ID)).thenReturn(account);
        when(accountTokenService.issue(eq(account.getId()), eq(AccountToken.Kind.APP), any())).thenReturn(issued("new"));

        mockMvc.perform(post("/api/session/upgrade").header("Authorization", "Bearer old"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("new"))
                .andExpect(jsonPath("$.accountId").value(account.getId().toString()));
        verify(appAuthService).revoke("old");
    }

    @Test
    void upgrade_withUnknownToken_returns401() throws Exception {
        when(appAuthService.resolve("nope")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/session/upgrade").header("Authorization", "Bearer nope"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void callback_forWebLogin_signsInToAccount_andHonoursNext() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionAttributes.LOGIN_NEXT, "/playing-stats.html");
        when(steamOpenID.verify(anyString(), anyMap())).thenReturn(STEAM_ID);
        when(accountService.signInWithSteam(STEAM_ID)).thenReturn(account);

        mockMvc.perform(get("/steam/login/callback").session(session))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost/playing-stats.html"));
        verify(webSignIn).signIn(any(), any(), eq(account.getId()), eq(STEAM_ID));
    }

    @Test
    void login_ignoresNextThatIsNotAllowListed() throws Exception {
        when(steamOpenID.login(anyString())).thenReturn("https://steamcommunity.com/openid/login?x=1");
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(get("/steam/login").param("next", "https://evil.example").session(session))
                .andExpect(status().isFound());
        org.junit.jupiter.api.Assertions.assertNull(session.getAttribute(SessionAttributes.LOGIN_NEXT));
    }

    @Test
    void exchange_withBadCode_returns401() throws Exception {
        when(appAuthService.consumeCode("bad")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/session/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"bad\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void revoke_revokesBearerToken() throws Exception {
        mockMvc.perform(delete("/api/session/token").header("Authorization", "Bearer tok"))
                .andExpect(status().isNoContent());
        verify(appAuthService).revoke("tok");
        verify(accountTokenService).revokeSecret(AccountToken.Kind.APP, "tok");
    }
}
