package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.SteamOpenID;
import codes.sharky.steamwidget.service.AppAuthService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.SessionAttributes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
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
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        steamOpenID = mock(SteamOpenID.class);
        profileService = mock(ProfileService.class);
        appAuthService = mock(AppAuthService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new SteamOpenIDController(steamOpenID, profileService, appAuthService),
                new AppAuthController(appAuthService)).build();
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
    void exchange_returnsToken() throws Exception {
        when(appAuthService.exchange("abc")).thenReturn(Optional.of(
                new AppAuthService.IssuedToken("tok", STEAM_ID, Instant.parse("2027-03-12T10:00:00Z"))));

        mockMvc.perform(post("/api/session/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"abc\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("tok"))
                .andExpect(jsonPath("$.steamId").value(STEAM_ID))
                .andExpect(jsonPath("$.expiresAt").value("2027-03-12T10:00:00Z"));
    }

    @Test
    void exchange_withBadCode_returns401() throws Exception {
        when(appAuthService.exchange("bad")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/session/token").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"bad\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void revoke_revokesBearerToken() throws Exception {
        mockMvc.perform(delete("/api/session/token").header("Authorization", "Bearer tok"))
                .andExpect(status().isNoContent());
        verify(appAuthService).revoke("tok");
    }
}
