package codes.sharky.steamwidget.scheduled;

import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.service.AppAuthService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes expired app login codes, app tokens and account sign-in tokens once a day on the primary profile. */
@Component
@Slf4j
public class ScheduledAppAuthCleanup {

    private final AppAuthService appAuthService;
    private final AccountTokenService accountTokenService;
    private final Environment env;

    public ScheduledAppAuthCleanup(AppAuthService appAuthService, AccountTokenService accountTokenService, Environment env) {
        this.appAuthService = appAuthService;
        this.accountTokenService = accountTokenService;
        this.env = env;
    }

    @Scheduled(cron = "0 15 3 * * *")
    public void purgeExpired() {
        if (!env.acceptsProfiles(Profiles.of("primary"))) {
            return;
        }
        int removed = appAuthService.purgeExpired() + accountTokenService.purgeExpired();
        if (removed > 0) {
            log.info("Removed {} expired app auth record(s).", removed);
        }
    }
}
