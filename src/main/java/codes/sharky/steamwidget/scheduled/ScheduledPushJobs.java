package codes.sharky.steamwidget.scheduled;

import codes.sharky.steamwidget.service.PushTriggerService;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Time-based push notifications. All times are UTC; jobs run only on the primary profile. */
@Component
public class ScheduledPushJobs {

    private final PushTriggerService pushTriggerService;
    private final Environment env;

    public ScheduledPushJobs(PushTriggerService pushTriggerService, Environment env) {
        this.pushTriggerService = pushTriggerService;
        this.env = env;
    }

    @Scheduled(cron = "0 0 19 * * *", zone = "UTC")
    public void streakAtRisk() {
        if (primary()) {
            pushTriggerService.sendStreakAtRisk();
        }
    }

    @Scheduled(cron = "0 5 20 * * *", zone = "UTC")
    public void streakMilestones() {
        if (primary()) {
            pushTriggerService.sendStreakMilestones();
        }
    }

    @Scheduled(cron = "0 0 18 * * SUN", zone = "UTC")
    public void weeklyRecap() {
        if (primary()) {
            pushTriggerService.sendWeeklyRecap();
        }
    }

    /** Fires once, on the first day of the Wrapped window. */
    @Scheduled(cron = "0 0 17 25 12 *", zone = "UTC")
    public void wrappedReady() {
        if (primary()) {
            pushTriggerService.sendWrappedReady();
        }
    }

    private boolean primary() {
        return env.acceptsProfiles(Profiles.of("primary"));
    }
}
