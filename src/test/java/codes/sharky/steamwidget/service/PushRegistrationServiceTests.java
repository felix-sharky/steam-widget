package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.DeviceToken;
import codes.sharky.steamwidget.model.PushPrefs;
import codes.sharky.steamwidget.model.PushType;
import codes.sharky.steamwidget.repository.DeviceTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PushRegistrationServiceTests {

    private static final String ALICE = "76561198000000001";
    private static final String BOB = "76561198000000002";
    private static final String TOKEN_A = "ExponentPushToken[aaa]";
    private static final String TOKEN_B = "ExponentPushToken[bbb]";

    private final Map<String, DeviceToken> store = new LinkedHashMap<>();
    private PushRegistrationService service;

    @BeforeEach
    void setUp() {
        DeviceTokenRepository repository = mock(DeviceTokenRepository.class);
        when(repository.save(any(DeviceToken.class))).thenAnswer(invocation -> {
            DeviceToken device = invocation.getArgument(0);
            store.put(device.getToken(), device);
            return device;
        });
        when(repository.findById(anyString())).thenAnswer(invocation -> Optional.ofNullable(store.get(invocation.<String>getArgument(0))));
        when(repository.findBySteam64id(anyString())).thenAnswer(invocation -> store.values().stream()
                .filter(d -> d.getSteam64id().equals(invocation.getArgument(0))).toList());
        when(repository.findAll()).thenAnswer(invocation -> List.copyOf(store.values()));
        doAnswer(invocation -> {
            store.remove(((DeviceToken) invocation.getArgument(0)).getToken());
            return null;
        }).when(repository).delete(any(DeviceToken.class));
        service = new PushRegistrationService(repository);
    }

    @Test
    void register_isIdempotentPerToken() {
        service.register(ALICE, TOKEN_A, "ios");
        service.register(ALICE, TOKEN_A, "ios");

        assertEquals(1, store.size());
    }

    @Test
    void register_movesTokenToNewSteamId() {
        service.register(ALICE, TOKEN_A, "ios");
        service.register(BOB, TOKEN_A, "ios");

        assertEquals(BOB, store.get(TOKEN_A).getSteam64id());
        assertEquals(1, store.size());
    }

    @Test
    void newDevices_defaultToAllOff_andInheritAccountPrefs() {
        service.register(ALICE, TOKEN_A, "ios");
        assertEquals(new PushPrefs(false, false, false, false, false), service.prefsFor(ALICE));

        service.updatePrefs(ALICE, new PushPrefs(true, false, false, true, false));
        service.register(ALICE, TOKEN_B, "android");

        assertEquals(new PushPrefs(true, false, false, true, false), service.prefsFor(ALICE));
        assertTrue(store.get(TOKEN_B).isStreakAtRisk());
    }

    @Test
    void tokensFor_filtersByPref() {
        service.register(ALICE, TOKEN_A, "ios");
        service.register(BOB, TOKEN_B, "android");
        service.updatePrefs(ALICE, new PushPrefs(true, false, false, false, false));

        assertEquals(List.of(TOKEN_A), service.tokensFor(ALICE, PushType.STREAK_AT_RISK));
        assertTrue(service.tokensFor(ALICE, PushType.WEEKLY_RECAP).isEmpty());
        assertTrue(service.tokensFor(BOB, PushType.STREAK_AT_RISK).isEmpty());
    }

    @Test
    void steamIdsWith_listsDistinctOptedInAccounts() {
        service.register(ALICE, TOKEN_A, "ios");
        service.register(ALICE, TOKEN_B, "android");
        service.updatePrefs(ALICE, new PushPrefs(false, false, false, true, false));

        assertEquals(List.of(ALICE), service.steamIdsWith(PushType.WRAPPED_READY));
        assertTrue(service.steamIdsWith(PushType.STREAK_AT_RISK).isEmpty());
    }

    @Test
    void unregister_onlyRemovesOwnToken() {
        service.register(ALICE, TOKEN_A, "ios");

        assertFalse(service.unregister(BOB, TOKEN_A));
        assertEquals(1, store.size());
        assertTrue(service.unregister(ALICE, TOKEN_A));
        assertTrue(store.isEmpty());
    }

    @Test
    void removeInvalid_dropsToken() {
        service.register(ALICE, TOKEN_A, "ios");

        service.removeToken(TOKEN_A);

        assertTrue(store.isEmpty());
    }
}
