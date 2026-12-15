package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountIdentity;
import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.SteamTrackerService;
import codes.sharky.steamwidget.service.WebSignIn;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountControllerTests {

    private static final String STEAM_ID = "76561198000000001";
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private AccountService accountService;
    private AccountTokenService tokens;
    private ProfileService profileService;
    private SteamTrackerService steamTrackerService;
    private WebSignIn webSignIn;
    private MockMvc mockMvc;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        accountService = mock(AccountService.class);
        tokens = mock(AccountTokenService.class);
        profileService = mock(ProfileService.class);
        steamTrackerService = mock(SteamTrackerService.class);
        webSignIn = mock(WebSignIn.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                new AccountController(accountService, tokens, profileService, steamTrackerService, webSignIn)).build();
        session = new MockHttpSession();
        session.setAttribute(SessionAttributes.ACCOUNT_ID, ACCOUNT_ID.toString());
        when(accountService.find(ACCOUNT_ID)).thenReturn(Optional.of(new Account(ACCOUNT_ID, "Felix", Instant.EPOCH)));
        when(accountService.steamIdOf(ACCOUNT_ID)).thenReturn(Optional.of(STEAM_ID));
    }

    private MockHttpServletRequestBuilder tracking(String json) {
        return put("/api/account/tracking").session(session).contentType(MediaType.APPLICATION_JSON).content(json);
    }

    @Test
    void me_withoutSignIn_is401() throws Exception {
        mockMvc.perform(get("/api/account/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void me_returnsAccountSteamAndTracking() throws Exception {
        when(accountService.identitiesOf(ACCOUNT_ID)).thenReturn(List.of(
                new AccountIdentity(ACCOUNT_ID, AccountIdentity.Provider.STEAM, STEAM_ID, Instant.EPOCH)));
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(true);

        mockMvc.perform(get("/api/account/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(ACCOUNT_ID.toString()))
                .andExpect(jsonPath("$.steamId").value(STEAM_ID))
                .andExpect(jsonPath("$.tracking").value(true))
                .andExpect(jsonPath("$.identities[0].provider").value("STEAM"));
    }

    @Test
    void tracking_withoutConfirmation_is428_andChangesNothing() throws Exception {
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(true);

        mockMvc.perform(tracking("{\"enabled\":false}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.action").value("disable_tracking"));
        verify(profileService, never()).stopTrackingAndDeleteData(any());
    }

    @Test
    void tracking_disableConfirmed_stopsAndDeletesData() throws Exception {
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(true, false);

        mockMvc.perform(tracking("{\"enabled\":false,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        verify(profileService).stopTrackingAndDeleteData(STEAM_ID);
    }

    @Test
    void tracking_enableConfirmed_enables() throws Exception {
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(false, true);

        mockMvc.perform(tracking("{\"enabled\":true,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        verify(steamTrackerService).enableTracking(STEAM_ID);
    }

    @Test
    void tracking_sameState_isNoOpWithoutConfirmation() throws Exception {
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(true);

        mockMvc.perform(tracking("{\"enabled\":true}")).andExpect(status().isOk());
        verify(steamTrackerService, never()).enableTracking(any());
    }

    @Test
    void tracking_withoutSteam_is409() throws Exception {
        when(accountService.steamIdOf(ACCOUNT_ID)).thenReturn(Optional.empty());

        mockMvc.perform(tracking("{\"enabled\":true,\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("steam_not_linked"));
    }

    @Test
    void tracking_fromForeignOrigin_is403() throws Exception {
        mockMvc.perform(tracking("{\"enabled\":true,\"confirmed\":true}").header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden());
        verify(steamTrackerService, never()).enableTracking(any());
    }

    @Test
    void tracking_fromOwnOrigin_isAllowed() throws Exception {
        when(profileService.profileTrackingActive(STEAM_ID)).thenReturn(false, true);

        mockMvc.perform(tracking("{\"enabled\":true,\"confirmed\":true}").header("Origin", "https://localhost"))
                .andExpect(status().isOk());
    }

    @Test
    void deleteAccount_needsConfirmation_thenDeletesAndSignsOut() throws Exception {
        mockMvc.perform(delete("/api/account").session(session)).andExpect(status().isPreconditionRequired());
        verify(accountService, never()).delete(any());

        mockMvc.perform(delete("/api/account").param("confirmed", "true").session(session)).andExpect(status().isNoContent());
        verify(accountService).delete(ACCOUNT_ID);
        verify(webSignIn).signOut(any(), any());
    }

    @Test
    void linkTicket_onlyForAllowListedRedirect() throws Exception {
        mockMvc.perform(post("/api/account/steam/link-ticket").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"redirect\":\"https://evil.example\"}"))
                .andExpect(status().isBadRequest());

        AccountToken ticket = new AccountToken(ACCOUNT_ID, AccountToken.Kind.LINK_TICKET, "h", null, Instant.EPOCH,
                Instant.parse("2026-12-13T10:02:00Z"));
        when(tokens.issue(eq(ACCOUNT_ID), eq(AccountToken.Kind.LINK_TICKET), isNull()))
                .thenReturn(new AccountTokenService.Issued("ticket123", ticket));
        mockMvc.perform(post("/api/account/steam/link-ticket").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"redirect\":\"steamwidget://linked\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("http://localhost/steam/link?ticket=ticket123&redirect=steamwidget://linked"));
    }

    @Test
    void unlink_lastIdentity_is409() throws Exception {
        when(accountService.unlink(ACCOUNT_ID, AccountIdentity.Provider.STEAM)).thenReturn(AccountService.UnlinkResult.LAST_IDENTITY);

        mockMvc.perform(delete("/api/account/identities/steam").param("confirmed", "true").session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("last_identity"));
    }

    @Test
    void logout_viaBearer_revokesAppToken() throws Exception {
        mockMvc.perform(post("/api/account/logout").header("Authorization", "Bearer tok")
                        .requestAttr(SessionAttributes.BEARER_ACCOUNT_ID, ACCOUNT_ID))
                .andExpect(status().isNoContent());
        verify(tokens).revokeSecret(AccountToken.Kind.APP, "tok");
        verify(webSignIn, never()).signOut(any(), any());
    }

    @Test
    void sessions_marksCurrent() throws Exception {
        AccountToken web = new AccountToken(ACCOUNT_ID, AccountToken.Kind.WEB, "h", "Firefox on Linux", Instant.EPOCH, Instant.MAX);
        web.setId(5L);
        session.setAttribute(SessionAttributes.WEB_TOKEN_ID, 5L);
        when(tokens.activeSignIns(ACCOUNT_ID)).thenReturn(List.of(web));

        mockMvc.perform(get("/api/account/sessions").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].label").value("Firefox on Linux"));
    }

}
