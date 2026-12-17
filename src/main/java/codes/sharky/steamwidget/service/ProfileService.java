package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.Hit;
import codes.sharky.steamwidget.entity.PlayingTracker;
import codes.sharky.steamwidget.entity.Profile;
import codes.sharky.steamwidget.model.PageAudience;
import codes.sharky.steamwidget.repository.HitRepository;
import codes.sharky.steamwidget.repository.OnlineStatusTrackerRepository;
import codes.sharky.steamwidget.repository.PlayingTrackerRepository;
import codes.sharky.steamwidget.repository.ProfileRepository;
import org.jetbrains.annotations.NotNull;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ProfileService {

    private final ProfileRepository repository;
    private final HitRepository hitRepository;
    private final PlayingTrackerRepository playingTrackerRepository;

    private final OnlineStatusTrackerRepository onlineStatusTrackerRepository;

    public ProfileService(ProfileRepository repository, HitRepository hitRepository, PlayingTrackerRepository playingTrackerRepository,
                          OnlineStatusTrackerRepository onlineStatusTrackerRepository) {
        this.onlineStatusTrackerRepository = onlineStatusTrackerRepository;
        this.repository = repository;
        this.hitRepository = hitRepository;
        this.playingTrackerRepository = playingTrackerRepository;
    }

    /**
     * Retrieves the profile information for a given Steam ID. If the profile does not exist, it returns a new, empty Profile object.
     *
     * @param steamId The Steam ID of the profile to retrieve.
     * @return A Profile object containing the profile information. Returns an empty Profile object if the profile does not exist.
     */
    public Profile getProfile(String steamId) {
        Optional<Profile> profileOptional = repository.findById(steamId);
        return profileOptional.orElseGet(Profile::new);
    }

    /**
     * Retrieves the total number of hits for a given profile identified by the Steam ID.
     *
     * @param steamId The Steam ID of the profile for which the hit count is being queried.
     * @return The total number of hits for the profile. Returns 0 if the profile does not exist.
     */
    public long getProfileHitByProfile(String steamId) {
        Optional<Profile> profileOptional = repository.findById(steamId);
        if (profileOptional.isPresent()) {
            return profileOptional.get().getHits();
        } else {
            return 0;
        }
    }

    /**
     * Asynchronously adds a hit to a profile identified by the Steam ID. If the profile does not exist, it creates a new profile
     * with the given Steam ID and name, initializing the hit count to 1. Otherwise, it increments the hit count for the existing profile.
     * Additionally, it records the hit details including the Steam ID, timestamp, purpose, and IP address in the Hit entity.
     *
     * @param steamId       The Steam ID of the user for whom the hit is being recorded.
     * @param name          The name of the user associated with the Steam ID.
     * @param purpose       The reason for the hit, describing why the user's information was accessed.
     * @param ip            The IP address from which the request to access the user's information originated.
     * @param localDateTime The timestamp when the hit occurred.
     */
    @Async
    public void addHitToProfile(String steamId, String name, String purpose, String ip, LocalDateTime localDateTime) {
        if (!repository.existsById(steamId)) {
            Profile profile = new Profile(steamId, name, 1L);
            repository.save(profile);
        } else {
            repository.incrementHits(steamId, name);
        }

        Hit hit = new Hit(steamId, localDateTime, purpose, ip);
        hitRepository.save(hit);
    }

    /**
     * Inserts a new profile or updates an existing profile with the given Steam ID, name, and tracking status.
     * If the profile does not exist, it creates a new profile with the provided details and initializes the hit count to 0.
     * If the profile already exists, it updates the name and tracking status of the existing profile.
     *
     * @param steamId  The Steam ID of the profile to be inserted or updated.
     * @param name     The name of the user associated with the Steam ID.
     * @param tracking The tracking status indicating whether tracking is enabled for this profile.
     */
    public void upsertProfileTracking(String steamId, String name, boolean tracking) {
        if (!repository.existsById(steamId)) {
            Profile profile = new Profile(steamId, name, 0L, tracking, false);
            repository.save(profile);
        } else {
            repository.updateNameAndTracking(steamId, name, tracking);
        }
    }

    /**
     * Inserts a new profile or updates an existing profile with the given Steam ID, name, and caching status.
     * If the profile does not exist, it creates a new profile with the provided details and initializes the hit count to 0.
     * If the profile already exists, it updates the name and caching status of the existing profile.
     *
     * @param steamId  The Steam ID of the profile to be inserted or updated.
     * @param name     The name of the user associated with the Steam ID.
     * @param caching  The caching status indicating whether caching is enabled for this profile.
     */
    public void upsertProfileCaching(String steamId, String name, boolean caching) {
        if (!repository.existsById(steamId)) {
            Profile profile = new Profile(steamId, name, 0L, false, caching);
            repository.save(profile);
        } else {
            repository.updateNameAndCaching(steamId, name, caching);
        }
    }

    /**
     * Checks if profile tracking is active for a given Steam ID by verifying if a profile with the specified Steam ID exists and has tracking enabled.
     * If the profile exists and tracking is enabled, it returns true; otherwise, it returns false.
     * This method is used to determine whether tracking is active for a specific profile based on the Steam ID.
     *
     * @param steamId The Steam ID of the profile for which to check if tracking is active.
     * @return true if tracking is active for the profile with the specified Steam ID, false otherwise.
     */
    public boolean profileTrackingActive(String steamId) {
        return repository.existsBySteam64idAndTrackingIsTrue(steamId);
    }


    public boolean profileCachingActive(String steamId) {
        return repository.existsBySteam64idAndCachingIsTrue(steamId);
    }

    public List<Profile> getProfilesWithCachingBefore(LocalDateTime lastrequestBefore) {
        return repository.findAllByCachingIsTrueAndProfileCache_LastrequestBefore(lastrequestBefore);
    }

    public List<Profile> getProfilesWithCaching() {
        return repository.findAllByCachingIsTrue();
    }

    /**
     * Turns tracking off for a profile and deletes all of its recorded play data. Unlike
     * {@link SteamTrackerService#disableTracking(String)} this needs no Steam API call, and it
     * deletes the data even when tracking was already off.
     *
     * @param steamId Steam ID whose tracking should stop
     */
    public void stopTrackingAndDeleteData(String steamId) {
        repository.findById(steamId)
                .filter(profile -> Boolean.TRUE.equals(profile.getTracking()))
                .ifPresent(profile -> repository.updateNameAndTracking(steamId, profile.getName(), false));
        resetPlayerTrackers(steamId);
        setOnlineTracking(steamId, false);
    }

    /**
     * Who may see the profile's page, stats and Wrapped. Profiles without a row are public.
     */
    public PageAudience getPageAudience(String steamId) {
        return repository.findById(steamId).map(Profile::getPageAudience).orElse(PageAudience.PUBLIC);
    }

    /**
     * Sets who may see the profile's page, stats and Wrapped, creating the profile row if needed.
     */
    public void setPageAudience(String steamId, PageAudience audience) {
        if (repository.existsById(steamId)) {
            repository.updatePageAudience(steamId, audience);
        } else {
            Profile profile = new Profile(steamId, null, 0L);
            profile.setPageAudience(audience);
            repository.save(profile);
        }
    }

    /**
     * Whether online status tracking is switched on for a profile.
     */
    public boolean profileOnlineTrackingActive(String steamId) {
        return repository.existsBySteam64idAndOnlineTrackingIsTrue(steamId);
    }

    /**
     * Turns online status tracking on or off. Enabling requires play tracking; disabling deletes the
     * recorded status history.
     *
     * @throws IllegalStateException when enabling while play tracking is off
     */
    public void setOnlineTracking(String steamId, boolean enabled) {
        if (enabled) {
            if (!profileTrackingActive(steamId)) {
                throw new IllegalStateException("Play tracking must be enabled first");
            }
            repository.setOnlineTracking(steamId, true);
        } else {
            repository.setOnlineTracking(steamId, false);
            onlineStatusTrackerRepository.deleteAllBySteam64id(steamId);
        }
    }

    /**
     * Retrieves all profiles with online status tracking enabled.
     */
    public List<Profile> getProfilesWithOnlineTracking() {
        return repository.findAllByOnlineTrackingIsTrue();
    }

    public void resetPlayerTrackers(String steamId) {
        playingTrackerRepository.deleteAllBySteam64id(steamId);
    }

    /**
     * Retrieves a list of all profiles that have tracking enabled.
     *
     * @return A list of {@link Profile} objects with tracking enabled.
     */
    public List<Profile> getProfilesWithTracking() {
        return repository.findAllByTrackingIsTrue();
    }

    /**
     * Retrieves the most recent {@link PlayingTracker} entry for a given Steam ID and application ID (game).
     * If no entry is found, it returns a new, empty {@link PlayingTracker} object.
     *
     * @param steamId The Steam ID of the user.
     * @param appId   The application ID (game) for which the playing tracker is being queried.
     * @return A {@link PlayingTracker} object containing the most recent playing tracker information.
     *         Returns an empty {@link PlayingTracker} object if no entry is found.
     */
    public Optional<PlayingTracker> getLastPlayingTracker(String steamId, String appId) {
        return playingTrackerRepository.findFirstBySteam64idAndGameOrderByDatetimeDesc(steamId, appId);
    }

    /**
     * Saves a {@link PlayingTracker} entity to the database.
     *
     * @param playingTracker The {@link PlayingTracker} object to be saved.
     */
    public void savePlayingTracker(PlayingTracker playingTracker) {
        playingTrackerRepository.save(playingTracker);
    }

    /**
     * Retrieves the number of hits for a given profile identified by the Steam ID, optionally filtered by purpose.
     * If the purpose is not specified (empty string), it returns the total hit count for the profile.
     *
     * @param steamId The Steam ID of the profile for which the hit count is being queried.
     * @param purpose The purpose for filtering the hits. If empty, all hits for the profile are counted.
     * @return The number of hits for the profile, filtered by purpose if specified.
     */
    public long getHitByProfileAndPurpose(String steamId, @NotNull String purpose) {
        if (purpose.isEmpty()) {
            return hitRepository.countHitsBySteam64id(steamId);
        } else {
            return hitRepository.countHitsBySteam64idAndPurpose(steamId, purpose);
        }
    }

    /**
     * Claims a profile's page for the Steam account that just logged in. Creates the profile
     * row if it doesn't exist yet (e.g. a profile that's never been viewed or tracked before).
     *
     * @param steamId Steam ID of the profile being claimed
     */
    public void claimProfile(String steamId) {
        if (!repository.existsById(steamId)) {
            Profile profile = new Profile(steamId, null, 0L);
            profile.setClaimed(true);
            profile.setClaimedAt(LocalDateTime.now());
            repository.save(profile);
        } else {
            repository.claimProfile(steamId, LocalDateTime.now());
        }
    }

    /**
     * Reverts a profile's page to its unclaimed default state: unclaimed, un-timestamped, and
     * every section visibility flag reset to shown.
     *
     * @param steamId Steam ID of the profile being un-claimed
     */
    public void unclaimProfile(String steamId) {
        repository.unclaimProfile(steamId);
    }

    /**
     * Updates which sections a claimed profile's page shows.
     */
    public void updateSectionVisibility(String steamId, boolean showNowPlaying, boolean showHeadlineStats,
                                         boolean showTopGames, boolean showWidgetGallery) {
        repository.updateSectionVisibility(steamId, showNowPlaying, showHeadlineStats, showTopGames, showWidgetGallery);
    }

    /**
     * @return true if the profile has been claimed by its owner.
     */
    public boolean isProfileClaimed(String steamId) {
        return repository.existsBySteam64idAndClaimedIsTrue(steamId);
    }

    /**
     * @return every claimed profile that is visible to everyone, for building the sitemap.
     */
    public List<Profile> getClaimedProfiles() {
        return repository.findAllByClaimedIsTrue().stream()
                .filter(profile -> profile.getPageAudience() == PageAudience.PUBLIC)
                .toList();
    }

}
