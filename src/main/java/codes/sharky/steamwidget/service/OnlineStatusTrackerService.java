package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.OnlineStatusTracker;
import codes.sharky.steamwidget.entity.Profile;
import com.lukaspradel.steamapi.data.json.playersummaries.Player;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import codes.sharky.steamwidget.repository.OnlineStatusTrackerRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Polls the Steam persona state of profiles that opted in to online status tracking and records changes.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OnlineStatusTrackerService {

    private static final int BATCH_SIZE = 100;

    private final ProfileService profileService;
    private final SteamWebAPIService steamWebAPIService;
    private final OnlineStatusTrackerRepository repository;

    /**
     * Fetches the persona state of all opted-in profiles in batches of 100 and stores a row for each
     * profile whose state differs from the last stored one (or that has none yet).
     */
    public void trackOnlineStatus() {
        List<String> steamIds = profileService.getProfilesWithOnlineTracking().stream().map(Profile::getSteam64id).toList();
        for (int i = 0; i < steamIds.size(); i += BATCH_SIZE) {
            List<String> batch = new ArrayList<>(steamIds.subList(i, Math.min(i + BATCH_SIZE, steamIds.size())));
            try {
                recordBatch(batch);
            } catch (Exception exception) {
                log.error("Failed to track online status for a batch of {} profiles", batch.size(), exception);
            }
        }
    }

    private void recordBatch(List<String> batch) {
        LocalDateTime now = LocalDateTime.now();
        for (Player player : steamWebAPIService.getUsersBySteamIds(batch)) {
            if (player.getSteamid() == null || player.getPersonastate() == null) {
                continue;
            }
            int state = Math.toIntExact(player.getPersonastate());
            boolean changed = repository.findFirstBySteam64idOrderByDatetimeDesc(player.getSteamid())
                    .map(last -> last.getPersonaState() != state)
                    .orElse(true);
            if (changed) {
                repository.save(new OnlineStatusTracker(player.getSteamid(), state, now));
            }
        }
    }
}
