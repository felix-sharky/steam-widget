package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.TrackingProfileInsightsActivity;
import codes.sharky.steamwidget.model.PushType;
import codes.sharky.steamwidget.repository.TrackingProfileInsightsActivityRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushTriggerServiceTests {

    private static final String ALICE = "76561198000000001";
    private static final String BOB = "76561198000000002";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    private final PushRegistrationService registration = mock(PushRegistrationService.class);
    private final TrackingProfileInsightsActivityRepository insights = mock(TrackingProfileInsightsActivityRepository.class);
    private final RecordingGateway gateway = new RecordingGateway();

    private PushTriggerService serviceOn(LocalDate date) {
        Clock clock = Clock.fixed(date.atTime(19, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        return new PushTriggerService(registration, gateway, insights, new YearEndService(), clock);
    }

    @BeforeEach
    void setUp() {
        when(registration.tokensFor(ALICE, PushType.STREAK_AT_RISK)).thenReturn(List.of("tokA"));
        when(registration.tokensFor(BOB, PushType.STREAK_AT_RISK)).thenReturn(List.of("tokB"));
        when(registration.steamIdsWith(PushType.STREAK_AT_RISK)).thenReturn(List.of(ALICE, BOB));
    }

    private void streak(String steamId, long days, LocalDate end) {
        TrackingProfileInsightsActivity row = mock(TrackingProfileInsightsActivity.class);
        when(row.getCurrentStreakDays()).thenReturn(days);
        when(row.getCurrentStreakEnd()).thenReturn(end);
        when(insights.findBySteam64id(steamId)).thenReturn(Optional.of(row));
    }

    @Test
    void streakAtRisk_sentOnlyWhenNoPlayToday_andPrefOn() {
        streak(ALICE, 5, TODAY.minusDays(1));
        streak(BOB, 5, TODAY);

        serviceOn(TODAY).sendStreakAtRisk();

        assertEquals(1, gateway.calls.size());
        assertEquals(List.of("tokA"), gateway.calls.get(0).tokens());
        assertTrue(gateway.calls.get(0).body().contains("5"));
    }

    @Test
    void streakAtRisk_skipsBrokenStreaksAndMissingStats() {
        streak(ALICE, 5, TODAY.minusDays(3)); // already broken
        when(insights.findBySteam64id(BOB)).thenReturn(Optional.empty()); // tracking never ran

        serviceOn(TODAY).sendStreakAtRisk();

        assertTrue(gateway.calls.isEmpty());
    }

    @Test
    void milestone_sentAt7_30_100Days_onlyOnTheDayReached() {
        when(registration.steamIdsWith(PushType.STREAK_MILESTONE)).thenReturn(List.of(ALICE, BOB));
        when(registration.tokensFor(ALICE, PushType.STREAK_MILESTONE)).thenReturn(List.of("tokA"));
        when(registration.tokensFor(BOB, PushType.STREAK_MILESTONE)).thenReturn(List.of("tokB"));

        for (long days : new long[]{7, 30, 100}) {
            gateway.calls.clear();
            streak(ALICE, days, TODAY);
            streak(BOB, days, TODAY);
            serviceOn(TODAY).sendStreakMilestones();
            assertEquals(2, gateway.calls.size(), "milestone " + days);
        }

        gateway.calls.clear();
        streak(ALICE, 8, TODAY);
        streak(BOB, 7, TODAY.minusDays(1)); // reached yesterday, not today
        serviceOn(TODAY).sendStreakMilestones();
        assertTrue(gateway.calls.isEmpty());
    }

    @Test
    void noTokens_noGatewayCall() {
        streak(ALICE, 5, TODAY.minusDays(1));
        when(registration.tokensFor(ALICE, PushType.STREAK_AT_RISK)).thenReturn(List.of());
        when(registration.steamIdsWith(PushType.STREAK_AT_RISK)).thenReturn(List.of(ALICE));

        serviceOn(TODAY).sendStreakAtRisk();

        assertTrue(gateway.calls.isEmpty());
    }

    @Test
    void gatewayFailure_doesNotBreakOtherUsers() {
        streak(ALICE, 5, TODAY.minusDays(1));
        streak(BOB, 6, TODAY.minusDays(1));
        gateway.failFirst = true;

        serviceOn(TODAY).sendStreakAtRisk();

        assertEquals(1, gateway.calls.size());
        assertEquals(List.of("tokB"), gateway.calls.get(0).tokens());
    }

    @Test
    void tokensReportedInvalid_areRemoved() {
        streak(ALICE, 5, TODAY.minusDays(1));
        when(registration.steamIdsWith(PushType.STREAK_AT_RISK)).thenReturn(List.of(ALICE));
        gateway.invalid = List.of("tokA");

        serviceOn(TODAY).sendStreakAtRisk();

        verify(registration).removeToken("tokA");
    }

    @Test
    void wrappedReady_sentOnlyInsideTheYearEndWindow() {
        when(registration.steamIdsWith(PushType.WRAPPED_READY)).thenReturn(List.of(ALICE));
        when(registration.tokensFor(ALICE, PushType.WRAPPED_READY)).thenReturn(List.of("tokA"));

        serviceOn(TODAY).sendWrappedReady();
        assertTrue(gateway.calls.isEmpty());

        serviceOn(LocalDate.of(2026, 12, 25)).sendWrappedReady();
        assertEquals(1, gateway.calls.size());
        assertTrue(gateway.calls.get(0).data().containsKey("route"));
    }

    @Test
    void weeklyRecap_goesToOptedInUsers() {
        when(registration.steamIdsWith(PushType.WEEKLY_RECAP)).thenReturn(List.of(ALICE));
        when(registration.tokensFor(ALICE, PushType.WEEKLY_RECAP)).thenReturn(List.of("tokA"));
        streak(ALICE, 12, TODAY);

        serviceOn(TODAY).sendWeeklyRecap();

        assertEquals(1, gateway.calls.size());
    }

    private record Call(List<String> tokens, String title, String body, Map<String, String> data) {
    }

    private static final class RecordingGateway implements PushGateway {
        final List<Call> calls = new ArrayList<>();
        boolean failFirst;
        List<String> invalid = List.of();

        @Override
        public List<String> send(List<String> tokens, String title, String body, Map<String, String> data) {
            if (failFirst) {
                failFirst = false;
                throw new IllegalStateException("push service down");
            }
            calls.add(new Call(tokens, title, body, data));
            return invalid;
        }
    }
}
