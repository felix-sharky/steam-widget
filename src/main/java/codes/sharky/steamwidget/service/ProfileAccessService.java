package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.model.AccessDecision;
import codes.sharky.steamwidget.model.PageAudience;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Decides whether a visitor may see a profile's page, stats and Wrapped, based on the owner's
 * {@link PageAudience}. Widget images don't go through this check.
 */
@Service
public class ProfileAccessService {

    private final ProfileService profileService;
    private final SteamWebAPIService steamWebAPIService;

    public ProfileAccessService(ProfileService profileService, SteamWebAPIService steamWebAPIService) {
        this.profileService = profileService;
        this.steamWebAPIService = steamWebAPIService;
    }

    /**
     * @param ownerSteamId Steam64 ID of the profile being viewed
     * @param viewerSteamId Steam64 ID the visitor is signed in with, if any
     */
    public AccessDecision decide(String ownerSteamId, Optional<String> viewerSteamId) {
        if (viewerSteamId.isPresent() && viewerSteamId.get().equals(ownerSteamId)) {
            return AccessDecision.ALLOWED;
        }
        return switch (profileService.getPageAudience(ownerSteamId)) {
            case PUBLIC -> AccessDecision.ALLOWED;
            case PRIVATE -> AccessDecision.PRIVATE;
            case FRIENDS -> viewerSteamId.isEmpty() ? AccessDecision.SIGN_IN_REQUIRED
                    : areFriends(ownerSteamId, viewerSteamId.get()) ? AccessDecision.ALLOWED : AccessDecision.NOT_A_FRIEND;
        };
    }

    /**
     * Friendship is checked on the owner's friend list first and the visitor's own as a fallback;
     * if neither list can be read, the visitor is not treated as a friend.
     */
    private boolean areFriends(String ownerSteamId, String viewerSteamId) {
        Optional<java.util.Set<String>> ownerFriends = steamWebAPIService.getFriendIds(ownerSteamId);
        if (ownerFriends.isPresent()) {
            return ownerFriends.get().contains(viewerSteamId);
        }
        return steamWebAPIService.getFriendIds(viewerSteamId).map(friends -> friends.contains(ownerSteamId)).orElse(false);
    }
}
