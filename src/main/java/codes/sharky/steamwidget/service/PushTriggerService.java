package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.TrackingProfileInsightsActivity;
import codes.sharky.steamwidget.model.PushType;
import codes.sharky.steamwidget.repository.TrackingProfileInsightsActivityRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Decides who gets which notification. Only accounts that opted in to a type are considered, a
 * failure for one account never affects the others, and "today" is the UTC date because the
 * insights views are date-based and no per-user time zone is stored.
 */
@Service
@Slf4j
public class PushTriggerService {

    static final Set<Long> MILESTONE_DAYS = Set.of(7L, 14L, 30L, 50L, 100L, 200L, 365L);

    private final PushRegistrationService registration;
    private final PushGateway gateway;
    private final TrackingProfileInsightsActivityRepository insights;
    private final YearEndService yearEndService;
    private final Clock clock;

    @Autowired
    public PushTriggerService(PushRegistrationService registration, PushGateway gateway,
                              TrackingProfileInsightsActivityRepository insights, YearEndService yearEndService) {
        this(registration, gateway, insights, yearEndService, Clock.systemUTC());
    }

    PushTriggerService(PushRegistrationService registration, PushGateway gateway,
                       TrackingProfileInsightsActivityRepository insights, YearEndService yearEndService, Clock clock) {
        this.registration = registration;
        this.gateway = gateway;
        this.insights = insights;
        this.yearEndService = yearEndService;
        this.clock = clock;
    }

    /** Streak is alive (last played yesterday) but nothing has been played yet today. */
    public void sendStreakAtRisk() {
        LocalDate today = today();
        forOptedIn(PushType.STREAK_AT_RISK, steamId -> activity(steamId)
                .filter(a -> days(a) > 0 && today.minusDays(1).equals(a.getCurrentStreakEnd()))
                .map(a -> message("Your streak is at risk",
                        days(a) + "-day streak: play something today to keep it going.", "home")));
    }

    /** The streak hit a milestone length today. */
    public void sendStreakMilestones() {
        LocalDate today = today();
        forOptedIn(PushType.STREAK_MILESTONE, steamId -> activity(steamId)
                .filter(a -> MILESTONE_DAYS.contains(days(a)) && today.equals(a.getCurrentStreakEnd()))
                .map(a -> message(days(a) + "-day streak!", "You've played " + days(a) + " days in a row.", "stats")));
    }

    public void sendWeeklyRecap() {
        forOptedIn(PushType.WEEKLY_RECAP, steamId -> Optional.of(activity(steamId)
                .map(a -> message("Your week on Steam",
                        "Current streak: " + days(a) + " days. Open the app for the full recap.", "stats"))
                .orElseGet(() -> message("Your week on Steam", "Open the app for your weekly recap.", "stats"))));
    }

    /** Only inside the year-end window; the scheduler also fires it just once, on its first day. */
    public void sendWrappedReady() {
        if (yearEndService.getWrapYear(today()).isEmpty()) {
            return;
        }
        forOptedIn(PushType.WRAPPED_READY, steamId -> Optional.of(
                message("Your Wrapped is ready", "See your year in games.", "wrapped")));
    }

    private void forOptedIn(PushType type, Function<String, Optional<Message>> decide) {
        for (String steamId : registration.steamIdsWith(type)) {
            try {
                decide.apply(steamId).ifPresent(m -> deliver(steamId, type, m));
            } catch (Exception exception) {
                log.error("Push {} failed for {}", type, steamId, exception);
            }
        }
    }

    private void deliver(String steamId, PushType type, Message message) {
        List<String> tokens = registration.tokensFor(steamId, type);
        if (tokens.isEmpty()) {
            return;
        }
        List<String> invalid = gateway.send(tokens, message.title(), message.body(), Map.of("route", message.route()));
        invalid.forEach(registration::removeToken);
    }

    private Optional<TrackingProfileInsightsActivity> activity(String steamId) {
        return insights.findBySteam64id(steamId);
    }

    private static long days(TrackingProfileInsightsActivity activity) {
        return activity.getCurrentStreakDays() == null ? 0 : activity.getCurrentStreakDays();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZoneOffset.UTC));
    }

    private static Message message(String title, String body, String route) {
        return new Message(title, body, route);
    }

    private record Message(String title, String body, String route) {
    }
}
