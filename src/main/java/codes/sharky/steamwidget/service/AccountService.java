package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountIdentity;
import codes.sharky.steamwidget.repository.AccountIdentityRepository;
import codes.sharky.steamwidget.repository.AccountRepository;
import com.lukaspradel.steamapi.data.json.playersummaries.Player;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Accounts and the identities people sign in with. Existing Steam users get their account lazily:
 * every place that learns a verified Steam ID calls {@link #findOrCreateForSteam(String)}.
 */
@Service
@Slf4j
public class AccountService {

    public enum LinkResult { LINKED, ALREADY_LINKED, MERGED, CONFLICT }

    public enum DiscordSignIn { SIGNED_IN, CONFLICT, NO_STEAM }

    /** {@code account} and {@code steamId} are null on a conflict or when there is no Steam connection to sign up with; {@code steamId} is also null for an account without Steam. */
    public record DiscordLogin(DiscordSignIn result, Account account, String steamId) {
    }

    public enum UnlinkResult { UNLINKED, NOT_LINKED, LAST_IDENTITY }

    private final AccountRepository accounts;
    private final AccountIdentityRepository identities;
    private final AccountTokenService tokens;
    private final AppAuthService appAuthService;
    private final ProfileService profileService;
    private final SteamWebAPIService steamWebAPIService;
    private final Clock clock;

    @Autowired
    public AccountService(AccountRepository accounts, AccountIdentityRepository identities, AccountTokenService tokens,
                          AppAuthService appAuthService, ProfileService profileService, SteamWebAPIService steamWebAPIService) {
        this(accounts, identities, tokens, appAuthService, profileService, steamWebAPIService, Clock.systemUTC());
    }

    AccountService(AccountRepository accounts, AccountIdentityRepository identities, AccountTokenService tokens,
                   AppAuthService appAuthService, ProfileService profileService, SteamWebAPIService steamWebAPIService, Clock clock) {
        this.accounts = accounts;
        this.identities = identities;
        this.tokens = tokens;
        this.appAuthService = appAuthService;
        this.profileService = profileService;
        this.steamWebAPIService = steamWebAPIService;
        this.clock = clock;
    }

    /** Returns the account that owns this Steam ID, creating account and identity on first sight. */
    @Transactional
    public Account findOrCreateForSteam(String steamId) {
        Instant now = clock.instant();
        Optional<AccountIdentity> existing = identities.findByProviderAndSubject(AccountIdentity.Provider.STEAM, steamId);
        if (existing.isPresent()) {
            Optional<Account> account = accounts.findById(existing.get().getAccountId());
            if (account.isPresent()) {
                return account.get();
            }
            identities.delete(existing.get()); // orphaned identity; recreate below
        }
        Account account = accounts.save(new Account(UUID.randomUUID(), personaName(steamId), now));
        identities.save(new AccountIdentity(account.getId(), AccountIdentity.Provider.STEAM, steamId, now));
        return account;
    }

    /** Records a successful sign-in with this account's Steam identity. */
    @Transactional
    public Account signInWithSteam(String steamId) {
        Account account = findOrCreateForSteam(steamId);
        Instant now = clock.instant();
        account.setLastLoginAt(now);
        identities.findByProviderAndSubject(AccountIdentity.Provider.STEAM, steamId).ifPresent(identity -> {
            identity.setLastUsedAt(now);
            identities.save(identity);
        });
        return accounts.save(account);
    }

    public Optional<Account> find(UUID accountId) {
        return accounts.findById(accountId);
    }

    public Optional<String> steamIdOf(UUID accountId) {
        return identities.findByAccountIdAndProvider(accountId, AccountIdentity.Provider.STEAM).map(AccountIdentity::getSubject);
    }

    public List<AccountIdentity> identitiesOf(UUID accountId) {
        return identities.findAllByAccountId(accountId);
    }

    /**
     * Links a Steam ID, already proven through Steam OpenID, to the account. If another account
     * holds it and has no other way to sign in (it was created by a Steam sign-in), that account is
     * folded into this one. If the other account also has Apple or Google, nothing changes.
     */
    @Transactional
    public LinkResult linkSteam(UUID accountId, String steamId) {
        Optional<AccountIdentity> holder = identities.findByProviderAndSubject(AccountIdentity.Provider.STEAM, steamId);
        Optional<AccountIdentity> current = identities.findByAccountIdAndProvider(accountId, AccountIdentity.Provider.STEAM);
        if (holder.isPresent() && holder.get().getAccountId().equals(accountId)) {
            return LinkResult.ALREADY_LINKED;
        }
        if (current.isPresent()) {
            // One Steam account per account: unlink the current one first.
            return LinkResult.CONFLICT;
        }
        Instant now = clock.instant();
        if (holder.isEmpty()) {
            identities.save(new AccountIdentity(accountId, AccountIdentity.Provider.STEAM, steamId, now));
            fillDisplayName(accountId, steamId);
            return LinkResult.LINKED;
        }
        UUID otherAccountId = holder.get().getAccountId();
        if (identities.findAllByAccountId(otherAccountId).size() > 1) {
            return LinkResult.CONFLICT;
        }
        AccountIdentity moved = holder.get();
        moved.setAccountId(accountId);
        moved.setLinkedAt(now);
        identities.save(moved);
        tokens.deleteAll(otherAccountId);
        accounts.deleteById(otherAccountId);
        fillDisplayName(accountId, steamId);
        return LinkResult.MERGED;
    }

    /**
     * Signs in with a Discord account whose verified Steam connection is {@code steamId}. A known Discord
     * ID signs in to its account ({@code steamId} may then be null: a hidden connection is fine); the connection is not compared, so a changed or hidden Steam connection
     * never locks anyone out. Otherwise the Steam ID's account gets the Discord identity, or a new account
     * is created with both.
     */
    @Transactional
    public DiscordLogin signInWithDiscord(String discordId, String discordName, String steamId) {
        Instant now = clock.instant();
        Optional<AccountIdentity> known = identities.findByProviderAndSubject(AccountIdentity.Provider.DISCORD, discordId);
        if (known.isPresent()) {
            Optional<Account> account = accounts.findById(known.get().getAccountId());
            if (account.isPresent()) {
                return discordSignedIn(account.get(), known.get(), steamId, now);
            }
            identities.delete(known.get()); // orphaned identity; recreate below
        }
        if (steamId == null) {
            return new DiscordLogin(DiscordSignIn.NO_STEAM, null, null);
        }
        Optional<AccountIdentity> steamHolder = identities.findByProviderAndSubject(AccountIdentity.Provider.STEAM, steamId);
        if (steamHolder.isPresent()) {
            Optional<Account> account = accounts.findById(steamHolder.get().getAccountId());
            if (account.isPresent()) {
                UUID accountId = account.get().getId();
                if (identities.findByAccountIdAndProvider(accountId, AccountIdentity.Provider.DISCORD).isPresent()) {
                    return new DiscordLogin(DiscordSignIn.CONFLICT, null, null);
                }
                AccountIdentity discord = identities.save(new AccountIdentity(accountId, AccountIdentity.Provider.DISCORD, discordId, now));
                return discordSignedIn(account.get(), discord, steamId, now);
            }
            identities.delete(steamHolder.get()); // orphaned identity; recreate below
        }
        String persona = personaName(steamId);
        String name = persona != null ? persona : discordName;
        Account account = accounts.save(new Account(UUID.randomUUID(), name, now));
        identities.save(new AccountIdentity(account.getId(), AccountIdentity.Provider.STEAM, steamId, now));
        AccountIdentity discord = identities.save(new AccountIdentity(account.getId(), AccountIdentity.Provider.DISCORD, discordId, now));
        return discordSignedIn(account, discord, steamId, now);
    }

    private DiscordLogin discordSignedIn(Account account, AccountIdentity discord, String connectionSteamId, Instant now) {
        String steamId = steamIdOf(account.getId()).orElse(null);
        if (steamId == null && connectionSteamId != null
                && linkSteam(account.getId(), connectionSteamId) != LinkResult.CONFLICT) {
            steamId = steamIdOf(account.getId()).orElse(null);
        }
        account.setLastLoginAt(now);
        discord.setLastUsedAt(now);
        identities.save(discord);
        return new DiscordLogin(DiscordSignIn.SIGNED_IN, accounts.save(account), steamId);
    }

    /** Links a Discord account, already proven through Discord OAuth. Never merges accounts. */
    @Transactional
    public LinkResult linkDiscord(UUID accountId, String discordId) {
        Optional<AccountIdentity> holder = identities.findByProviderAndSubject(AccountIdentity.Provider.DISCORD, discordId);
        if (holder.isPresent()) {
            return holder.get().getAccountId().equals(accountId) ? LinkResult.ALREADY_LINKED : LinkResult.CONFLICT;
        }
        if (identities.findByAccountIdAndProvider(accountId, AccountIdentity.Provider.DISCORD).isPresent()) {
            return LinkResult.CONFLICT;
        }
        identities.save(new AccountIdentity(accountId, AccountIdentity.Provider.DISCORD, discordId, clock.instant()));
        return LinkResult.LINKED;
    }

    /** Removes one sign-in identity. The last identity can't be removed; delete the account instead. */
    @Transactional
    public UnlinkResult unlink(UUID accountId, AccountIdentity.Provider provider) {
        Optional<AccountIdentity> identity = identities.findByAccountIdAndProvider(accountId, provider);
        if (identity.isEmpty()) {
            return UnlinkResult.NOT_LINKED;
        }
        if (identities.findAllByAccountId(accountId).size() <= 1) {
            return UnlinkResult.LAST_IDENTITY;
        }
        identities.delete(identity.get());
        return UnlinkResult.UNLINKED;
    }

    /**
     * Deletes the account with its identities and sign-in tokens. For a linked Steam ID it also turns
     * play tracking off, deletes the tracking data, un-claims the profile page and revokes the
     * Steam ID's older app tokens.
     */
    @Transactional
    public void delete(UUID accountId) {
        steamIdOf(accountId).ifPresent(steamId -> {
            profileService.stopTrackingAndDeleteData(steamId);
            if (profileService.isProfileClaimed(steamId)) {
                profileService.unclaimProfile(steamId);
            }
            appAuthService.revokeAllForSteamId(steamId);
        });
        tokens.deleteAll(accountId);
        identities.deleteAll(identities.findAllByAccountId(accountId));
        accounts.deleteById(accountId);
    }

    private void fillDisplayName(UUID accountId, String steamId) {
        accounts.findById(accountId).filter(a -> a.getDisplayName() == null || a.getDisplayName().isBlank()).ifPresent(a -> {
            a.setDisplayName(personaName(steamId));
            accounts.save(a);
        });
    }

    private String personaName(String steamId) {
        try {
            Player player = steamWebAPIService.getUserBySteamId(steamId);
            if (player != null && player.getPersonaname() != null && !player.getPersonaname().isBlank()) {
                return player.getPersonaname();
            }
        } catch (RuntimeException e) {
            log.warn("Could not load Steam persona for {}: {}", steamId, e.getMessage());
        }
        return null;
    }
}
