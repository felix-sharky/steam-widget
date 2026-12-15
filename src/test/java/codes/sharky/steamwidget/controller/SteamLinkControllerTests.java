package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.component.SteamOpenID;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.SessionAttributes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SteamLinkControllerTests {

    private static final String STEAM_ID = "76561198000000001";
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private SteamOpenID steamOpenID;
    private AccountService accountService;
    private AccountTokenService tokens;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        steamOpenID = mock(SteamOpenID.class);
        accountService = mock(AccountService.class);
        tokens = mock(AccountTokenService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new SteamLinkController(steamOpenID, accountService, tokens)).build();
        when(steamOpenID.login(anyString())).thenReturn("https://steamcommunity.com/openid/login?x=1");
    }

    @Test
    void web_notSignedIn_goesToLogin() throws Exception {
        mockMvc.perform(get("/steam/link"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "http://localhost/steam/login?next=/account.html"));
    }

    @Test
    void web_linksAndSetsSteamOnSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionAttributes.ACCOUNT_ID, ACCOUNT_ID.toString());
        mockMvc.perform(get("/steam/link").session(session))
                .andExpect(header().string("Location", "https://steamcommunity.com/openid/login?x=1"));

        when(steamOpenID.verify(anyString(), anyMap())).thenReturn(STEAM_ID);
        when(accountService.linkSteam(ACCOUNT_ID, STEAM_ID)).thenReturn(AccountService.LinkResult.MERGED);
        mockMvc.perform(get("/steam/link/callback").session(session))
                .andExpect(header().string("Location", "http://localhost/account.html?link=linked"));
        assertEquals(STEAM_ID, session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID));
        assertNull(session.getAttribute(SessionAttributes.LINK_ACCOUNT_ID));
    }

    @Test
    void app_ticketFlow_returnsToDeepLinkWithStatus() throws Exception {
        when(tokens.consumeLinkTicket("t1")).thenReturn(Optional.of(ACCOUNT_ID));
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/steam/link").param("ticket", "t1").param("redirect", "steamwidget://linked").session(session))
                .andExpect(status().isFound());

        when(steamOpenID.verify(anyString(), anyMap())).thenReturn(STEAM_ID);
        when(accountService.linkSteam(ACCOUNT_ID, STEAM_ID)).thenReturn(AccountService.LinkResult.CONFLICT);
        mockMvc.perform(get("/steam/link/callback").session(session))
                .andExpect(header().string("Location", "steamwidget://linked?status=conflict"));
        assertNull(session.getAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID));
    }

    @Test
    void app_rejectsUnknownRedirect_andBadTicket() throws Exception {
        mockMvc.perform(get("/steam/link").param("ticket", "t1").param("redirect", "https://evil.example"))
                .andExpect(status().isBadRequest());

        when(tokens.consumeLinkTicket("bad")).thenReturn(Optional.empty());
        mockMvc.perform(get("/steam/link").param("ticket", "bad").param("redirect", "steamwidget://linked"))
                .andExpect(header().string("Location", "steamwidget://linked?status=failed"));
        verify(accountService, never()).linkSteam(any(), any());
    }

    @Test
    void callback_withoutPendingLink_fails() throws Exception {
        mockMvc.perform(get("/steam/link/callback"))
                .andExpect(header().string("Location", "http://localhost/account.html?link=failed"));
        verify(steamOpenID, never()).verify(anyString(), anyMap());
    }
}
