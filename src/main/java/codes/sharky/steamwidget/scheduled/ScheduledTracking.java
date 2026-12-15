package codes.sharky.steamwidget.scheduled;

import codes.sharky.steamwidget.service.OnlineStatusTrackerService;
import codes.sharky.steamwidget.service.SteamTrackerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled job that triggers gameplay tracking for registered users when running on the primary profile.
 */
@Component
@EnableScheduling
@Slf4j
public class ScheduledTracking {

    private final SteamTrackerService steamTrackerService;
    private final OnlineStatusTrackerService onlineStatusTrackerService;
    private final Environment env;

    /**
     * Creates the scheduler with tracking service and environment used to gate execution by active profile.
     *
     * @param steamTrackerService service that performs tracking of registered users
     * @param onlineStatusTrackerService service that records online status changes
     * @param env                 environment to check active profiles
     */
    public ScheduledTracking(SteamTrackerService steamTrackerService, OnlineStatusTrackerService onlineStatusTrackerService, Environment env) {
        this.steamTrackerService = steamTrackerService;
        this.onlineStatusTrackerService = onlineStatusTrackerService;
        this.env = env;
    }

    /**
     * Runs tracking each hour on the hour when the application is running under the "primary" profile.
     */
    @Scheduled(cron = "0 0 * * * *")
    public void scheduledTracking() {
        if (env.acceptsProfiles(Profiles.of("primary"))) {
            log.debug("Starting scheduled tracking of registered users.");
            steamTrackerService.trackRegisteredUsers();
        }
    }

    /**
     * Records online status changes every five minutes under the "primary" profile.
     */
    @Scheduled(cron = "0 */5 * * * *")
    public void scheduledOnlineTracking() {
        if (env.acceptsProfiles(Profiles.of("primary"))) {
            onlineStatusTrackerService.trackOnlineStatus();
        }
    }

}
