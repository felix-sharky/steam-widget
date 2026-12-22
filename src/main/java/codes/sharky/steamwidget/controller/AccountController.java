package codes.sharky.steamwidget.controller;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountIdentity;
import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.service.AccountService;
import codes.sharky.steamwidget.service.AccountTokenService;
import codes.sharky.steamwidget.entity.Profile;
import codes.sharky.steamwidget.model.PageAudience;
import codes.sharky.steamwidget.service.ProfileService;
import codes.sharky.steamwidget.service.RequestIdentity;
import codes.sharky.steamwidget.service.SessionAttributes;
import codes.sharky.steamwidget.service.SteamTrackerService;
import codes.sharky.steamwidget.service.WebSignIn;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The signed-in account: who it is, its sign-ins, the play tracking toggle, Steam linking and
 * deletion. Works with the web session cookie and with app bearer tokens alike. Cookie-based writes
 * are refused when the browser reports a different {@code Origin}.
 */
@RestController
public class AccountController {

    /** Deep links the app may be sent back to after linking; anything else is refused. */
    static final Set<String> ALLOWED_LINK_REDIRECTS = Set.of("steamwidget://linked");

    private final AccountService accountService;
    private final AccountTokenService tokens;
    private final ProfileService profileService;
    private final SteamTrackerService steamTrackerService;
    private final WebSignIn webSignIn;

    public AccountController(AccountService accountService, AccountTokenService tokens, ProfileService profileService,
                             SteamTrackerService steamTrackerService, WebSignIn webSignIn) {
        this.accountService = accountService;
        this.tokens = tokens;
        this.profileService = profileService;
        this.steamTrackerService = steamTrackerService;
        this.webSignIn = webSignIn;
    }

    public record IdentityView(String provider, Instant linkedAt) {
    }

    public record AccountView(String accountId, String displayName, String email, String steamId,
                              List<IdentityView> identities, Boolean tracking) {
    }

    public record SignInView(long id, String kind, String label, Instant createdAt, Instant lastUsedAt, boolean current) {
    }

    public record TrackingView(String steamId, boolean enabled) {
    }

    public record OnlineTrackingView(String steamId, boolean enabled, boolean available) {
    }

    public record PageSettingsView(String steamId, boolean claimed, PageAudience audience, boolean showNowPlaying,
                                   boolean showHeadlineStats, boolean showTopGames) {
    }

    /** Every field is optional; only the ones sent are changed. */
    public record PageSettingsRequest(Boolean claimed, PageAudience audience, Boolean showNowPlaying,
                                      Boolean showHeadlineStats, Boolean showTopGames) {
    }

    public record TrackingRequest(Boolean enabled, Boolean confirmed) {
    }

    public record ConfirmationRequired(String error, String action, String message) {
    }

    public record LinkTicketRequest(String redirect) {
    }

    public record LinkTicketResponse(String url, Instant expiresAt) {
    }

    @GetMapping("/api/account/me")
    public ResponseEntity<AccountView> me(HttpServletRequest request) {
        Optional<Account> account = RequestIdentity.accountId(request).flatMap(accountService::find);
        if (account.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        UUID accountId = account.get().getId();
        Optional<String> steamId = accountService.steamIdOf(accountId);
        List<IdentityView> identities = accountService.identitiesOf(accountId).stream()
                .map(i -> new IdentityView(i.getProvider().name(), i.getLinkedAt()))
                .toList();
        return ResponseEntity.ok(new AccountView(accountId.toString(), account.get().getDisplayName(), account.get().getEmail(),
                steamId.orElse(null), identities, steamId.map(profileService::profileTrackingActive).orElse(null)));
    }

    @GetMapping("/api/account/sessions")
    public ResponseEntity<List<SignInView>> sessions(HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Long currentId = currentTokenId(request);
        return ResponseEntity.ok(tokens.activeSignIns(accountId.get()).stream()
                .map(t -> new SignInView(t.getId(), t.getKind().name(), t.getLabel(), t.getCreatedAt(), t.getLastUsedAt(),
                        t.getId().equals(currentId)))
                .toList());
    }

    /** Signs the account out on every device, this one included. */
    @PostMapping("/api/account/logout-all")
    public ResponseEntity<Void> logoutAll(HttpServletRequest request, HttpServletResponse response) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        tokens.revokeAll(accountId.get());
        if (!RequestIdentity.isBearerRequest(request)) {
            webSignIn.signOut(request, response);
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/account/sessions/{id}")
    public ResponseEntity<Void> revokeSession(@PathVariable long id, HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return tokens.revokeById(accountId.get(), id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/api/account/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        signOutCaller(request, response);
        return ResponseEntity.noContent().build();
    }

    /** Deletes the account, its sign-ins and, for a linked Steam ID, its tracking data. */
    @DeleteMapping("/api/account")
    public ResponseEntity<?> deleteAccount(@RequestParam(defaultValue = "false") boolean confirmed,
                                           HttpServletRequest request, HttpServletResponse response) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (!confirmed) {
            return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED).body(new ConfirmationRequired("confirmation_required",
                    "delete_account", "Deleting your account signs you out everywhere, turns off play tracking and deletes "
                    + "your tracking data. This can't be undone."));
        }
        accountService.delete(accountId.get());
        if (!RequestIdentity.isBearerRequest(request)) {
            webSignIn.signOut(request, response);
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/account/tracking")
    public ResponseEntity<?> tracking(HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        return ResponseEntity.ok(new TrackingView(steamId.get(), profileService.profileTrackingActive(steamId.get())));
    }

    /**
     * Turns play tracking on or off for the account's Steam ID. The change only happens with
     * {@code "confirmed": true}; without it the answer is 428 with what the change would do.
     * Turning it off deletes all recorded play data.
     */
    @PutMapping("/api/account/tracking")
    public ResponseEntity<?> setTracking(@RequestBody(required = false) TrackingRequest body, HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (body == null || body.enabled() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "enabled_required"));
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        boolean wanted = body.enabled();
        if (profileService.profileTrackingActive(steamId.get()) == wanted) {
            return ResponseEntity.ok(new TrackingView(steamId.get(), wanted));
        }
        if (!Boolean.TRUE.equals(body.confirmed())) {
            return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED).body(wanted
                    ? new ConfirmationRequired("confirmation_required", "enable_tracking",
                    "Steam Widget will check your recently played games every hour and keep the history for your stats and Wrapped.")
                    : new ConfirmationRequired("confirmation_required", "disable_tracking",
                    "Recording stops now and your recorded play sessions are deleted. This can't be undone."));
        }
        if (wanted) {
            steamTrackerService.enableTracking(steamId.get());
        } else {
            profileService.stopTrackingAndDeleteData(steamId.get());
        }
        return ResponseEntity.ok(new TrackingView(steamId.get(), profileService.profileTrackingActive(steamId.get())));
    }

    @GetMapping("/api/account/profile-page")
    public ResponseEntity<?> profilePage(HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        return ResponseEntity.ok(pageSettingsView(steamId.get()));
    }

    /**
     * Changes the settings of the account's public page: who can see it ({@code audience}), whether
     * it is claimed (indexable, with section toggles) and which sections show. Only the fields sent
     * change. Section toggles need a claimed page (409 {@code not_claimed}).
     */
    @PutMapping("/api/account/profile-page")
    public ResponseEntity<?> setProfilePage(@RequestBody(required = false) PageSettingsRequest body, HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (body == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "body_required"));
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        String id = steamId.get();
        if (body.audience() != null) {
            profileService.setPageAudience(id, body.audience());
        }
        if (body.claimed() != null && body.claimed() != profileService.isProfileClaimed(id)) {
            if (body.claimed()) {
                profileService.claimProfile(id);
            } else {
                profileService.unclaimProfile(id);
            }
        }
        boolean sectionChange = body.showNowPlaying() != null || body.showHeadlineStats() != null || body.showTopGames() != null;
        if (sectionChange) {
            if (!profileService.isProfileClaimed(id)) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "not_claimed"));
            }
            Profile profile = profileService.getProfile(id);
            profileService.updateSectionVisibility(id,
                    body.showNowPlaying() != null ? body.showNowPlaying() : Boolean.TRUE.equals(profile.getShowNowPlaying()),
                    body.showHeadlineStats() != null ? body.showHeadlineStats() : Boolean.TRUE.equals(profile.getShowHeadlineStats()),
                    body.showTopGames() != null ? body.showTopGames() : Boolean.TRUE.equals(profile.getShowTopGames()),
                    Boolean.TRUE.equals(profile.getShowWidgetGallery()));
        }
        return ResponseEntity.ok(pageSettingsView(id));
    }

    private PageSettingsView pageSettingsView(String steamId) {
        Profile profile = profileService.getProfile(steamId);
        return new PageSettingsView(steamId, Boolean.TRUE.equals(profile.getClaimed()), profileService.getPageAudience(steamId),
                Boolean.TRUE.equals(profile.getShowNowPlaying()), Boolean.TRUE.equals(profile.getShowHeadlineStats()),
                Boolean.TRUE.equals(profile.getShowTopGames()));
    }

    @GetMapping("/api/account/tracking/online")
    public ResponseEntity<?> onlineTracking(HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        return ResponseEntity.ok(onlineView(steamId.get()));
    }

    /**
     * Turns online status tracking on or off for the account's Steam ID. Needs play tracking to be on.
     * Like play tracking, the change only happens with {@code "confirmed": true}; turning it off
     * deletes the recorded status history.
     */
    @PutMapping("/api/account/tracking/online")
    public ResponseEntity<?> setOnlineTracking(@RequestBody(required = false) TrackingRequest body, HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (body == null || body.enabled() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "enabled_required"));
        }
        Optional<String> steamId = accountService.steamIdOf(accountId.get());
        if (steamId.isEmpty()) {
            return steamNotLinked();
        }
        boolean wanted = body.enabled();
        if (wanted && !profileService.profileTrackingActive(steamId.get())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "tracking_required"));
        }
        if (profileService.profileOnlineTrackingActive(steamId.get()) == wanted) {
            return ResponseEntity.ok(onlineView(steamId.get()));
        }
        if (!Boolean.TRUE.equals(body.confirmed())) {
            return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED).body(wanted
                    ? new ConfirmationRequired("confirmation_required", "enable_online_tracking",
                    "Steam Widget will check every few minutes whether you are online on Steam and keep that history for your stats.")
                    : new ConfirmationRequired("confirmation_required", "disable_online_tracking",
                    "Recording stops now and your recorded online status history is deleted. This can't be undone."));
        }
        profileService.setOnlineTracking(steamId.get(), wanted);
        return ResponseEntity.ok(onlineView(steamId.get()));
    }

    private OnlineTrackingView onlineView(String steamId) {
        return new OnlineTrackingView(steamId, profileService.profileOnlineTrackingActive(steamId),
                profileService.profileTrackingActive(steamId));
    }

    /**
     * Gives the app a single-use, two-minute URL that opens the Steam linking flow in a browser,
     * which has no session of its own.
     */
    @PostMapping("/api/account/steam/link-ticket")
    public ResponseEntity<?> linkTicket(@RequestBody(required = false) LinkTicketRequest body, HttpServletRequest request) {
        return issueLinkTicket(body, request, "/steam/link");
    }

    /** Same as the Steam ticket, for the Discord linking flow. */
    @PostMapping("/api/account/discord/link-ticket")
    public ResponseEntity<?> discordLinkTicket(@RequestBody(required = false) LinkTicketRequest body, HttpServletRequest request) {
        return issueLinkTicket(body, request, "/discord/link");
    }

    private ResponseEntity<?> issueLinkTicket(LinkTicketRequest body, HttpServletRequest request, String path) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        String redirect = body == null ? null : body.redirect();
        if (redirect == null || !ALLOWED_LINK_REDIRECTS.contains(redirect)) {
            return ResponseEntity.badRequest().body(Map.of("error", "redirect_not_allowed"));
        }
        AccountTokenService.Issued ticket = tokens.issue(accountId.get(), AccountToken.Kind.LINK_TICKET, null);
        String url = UriComponentsBuilder.fromUriString(baseUrl(request))
                .path(path)
                .queryParam("ticket", ticket.secret())
                .queryParam("redirect", redirect)
                .encode()
                .toUriString();
        return ResponseEntity.ok(new LinkTicketResponse(url, ticket.token().getExpiresAt()));
    }

    /** Removes a sign-in identity; the last one can't be removed. */
    @DeleteMapping("/api/account/identities/{provider}")
    public ResponseEntity<?> unlink(@PathVariable String provider, @RequestParam(defaultValue = "false") boolean confirmed,
                                    HttpServletRequest request) {
        Optional<UUID> accountId = RequestIdentity.accountId(request);
        if (accountId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (isCrossSite(request)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        AccountIdentity.Provider parsed;
        try {
            parsed = AccountIdentity.Provider.valueOf(provider.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
        if (!confirmed) {
            return ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED).body(new ConfirmationRequired("confirmation_required",
                    "unlink_" + parsed.name().toLowerCase(), "You won't be able to sign in with this account anymore."));
        }
        return switch (accountService.unlink(accountId.get(), parsed)) {
            case UNLINKED -> {
                HttpSession session = request.getSession(false);
                if (parsed == AccountIdentity.Provider.STEAM && session != null && !RequestIdentity.isBearerRequest(request)) {
                    session.removeAttribute(SessionAttributes.AUTHENTICATED_STEAM_ID);
                }
                yield ResponseEntity.noContent().build();
            }
            case NOT_LINKED -> ResponseEntity.notFound().build();
            case LAST_IDENTITY -> ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "last_identity"));
        };
    }

    private void signOutCaller(HttpServletRequest request, HttpServletResponse response) {
        if (RequestIdentity.isBearerRequest(request)) {
            tokens.revokeSecret(AccountToken.Kind.APP, RequestIdentity.bearerToken(request));
        } else {
            webSignIn.signOut(request, response);
        }
    }

    private static Long currentTokenId(HttpServletRequest request) {
        Object fromBearer = request.getAttribute(SessionAttributes.BEARER_TOKEN_ID);
        if (fromBearer instanceof Long id) {
            return id;
        }
        HttpSession session = request.getSession(false);
        Object fromSession = session == null ? null : session.getAttribute(SessionAttributes.WEB_TOKEN_ID);
        return fromSession instanceof Long id ? id : null;
    }

    private static ResponseEntity<Map<String, String>> steamNotLinked() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "steam_not_linked"));
    }

    /** A cookie-authenticated write whose browser-reported origin isn't this site's host. */
    static boolean isCrossSite(HttpServletRequest request) {
        if (RequestIdentity.isBearerRequest(request)) {
            return false;
        }
        String origin = request.getHeader("Origin");
        if (origin == null) {
            return false;
        }
        try {
            URI o = URI.create(origin);
            URI self = URI.create(baseUrl(request));
            // Host only: behind a TLS-terminating proxy the scheme and port seen here can differ.
            return o.getHost() == null || !o.getHost().equalsIgnoreCase(self.getHost());
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static String baseUrl(HttpServletRequest request) {
        return ServletUriComponentsBuilder.fromRequestUri(request).replacePath(null).replaceQuery(null).build().toUriString();
    }
}
