package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.model.PushPrefs;
import codes.sharky.steamwidget.service.PushRegistrationService;
import codes.sharky.steamwidget.service.SessionAttributes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PushControllerTests {

    private static final String STEAM_ID = "76561198000000001";
    private static final String TOKEN = "ExponentPushToken[abc]";

    private PushRegistrationService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(PushRegistrationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new PushController(service)).build();
    }

    @Test
    void register_requiresAuth() throws Exception {
        mockMvc.perform(post("/api/push/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expoPushToken\":\"" + TOKEN + "\",\"platform\":\"ios\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void register_storesDeviceForCaller() throws Exception {
        mockMvc.perform(post("/api/push/register").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expoPushToken\":\"" + TOKEN + "\",\"platform\":\"ios\"}"))
                .andExpect(status().isNoContent());
        verify(service).register(STEAM_ID, TOKEN, "ios");
    }

    @Test
    void register_rejectsMalformedTokenOrPlatform() throws Exception {
        mockMvc.perform(post("/api/push/register").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expoPushToken\":\"not-a-token\",\"platform\":\"ios\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/push/register").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expoPushToken\":\"" + TOKEN + "\",\"platform\":\"windows\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void prefs_getAndPut() throws Exception {
        when(service.prefsFor(STEAM_ID)).thenReturn(new PushPrefs(true, false, false, false, true));

        mockMvc.perform(get("/api/push/prefs").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.streakAtRisk").value(true))
                .andExpect(jsonPath("$.weeklyRecap").value(true));

        mockMvc.perform(put("/api/push/prefs").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"streakAtRisk\":true,\"streakMilestone\":true,\"nowPlaying\":false,\"wrappedReady\":false,\"weeklyRecap\":false}"))
                .andExpect(status().isNoContent());
        verify(service).updatePrefs(STEAM_ID, new PushPrefs(true, true, false, false, false));
    }

    @Test
    void prefs_requireAuth() throws Exception {
        mockMvc.perform(get("/api/push/prefs")).andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/push/prefs").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"streakAtRisk\":true,\"streakMilestone\":true,\"nowPlaying\":false,\"wrappedReady\":false,\"weeklyRecap\":false}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unregister_removesOwnToken_or404() throws Exception {
        when(service.unregister(STEAM_ID, TOKEN)).thenReturn(true);
        mockMvc.perform(delete("/api/push/register").param("token", TOKEN).requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID))
                .andExpect(status().isNoContent());

        when(service.unregister(STEAM_ID, "ExponentPushToken[zzz]")).thenReturn(false);
        mockMvc.perform(delete("/api/push/register").param("token", "ExponentPushToken[zzz]").requestAttr(SessionAttributes.BEARER_STEAM_ID, STEAM_ID))
                .andExpect(status().isNotFound());
    }
}
