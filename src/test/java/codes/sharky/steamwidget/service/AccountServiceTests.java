package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.Account;
import codes.sharky.steamwidget.entity.AccountIdentity;
import codes.sharky.steamwidget.repository.AccountIdentityRepository;
import codes.sharky.steamwidget.repository.AccountRepository;
import com.lukaspradel.steamapi.data.json.playersummaries.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountServiceTests {

    private static final String STEAM_ID = "76561198000000001";

    private final Map<UUID, Account> accountStore = new HashMap<>();
    private final List<AccountIdentity> identityStore = new ArrayList<>();
    private AccountTokenService tokens;
    private AppAuthService appAuthService;
    private ProfileService profileService;
    private AccountService service;

    @BeforeEach
    void setUp() {
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.save(any(Account.class))).thenAnswer(i -> {
            Account a = i.getArgument(0);
            accountStore.put(a.getId(), a);
            return a;
        });
        when(accounts.findById(any())).thenAnswer(i -> Optional.ofNullable(accountStore.get((UUID) i.getArgument(0))));
        doAnswer(i -> accountStore.remove((UUID) i.getArgument(0))).when(accounts).deleteById(any());

        AccountIdentityRepository identities = mock(AccountIdentityRepository.class);
        when(identities.save(any(AccountIdentity.class))).thenAnswer(i -> {
            AccountIdentity identity = i.getArgument(0);
            if (!identityStore.contains(identity)) {
                identityStore.add(identity);
            }
            return identity;
        });
        when(identities.findByProviderAndSubject(any(), any())).thenAnswer(i -> identityStore.stream()
                .filter(x -> x.getProvider() == i.getArgument(0) && x.getSubject().equals(i.getArgument(1))).findFirst());
        when(identities.findByAccountIdAndProvider(any(), any())).thenAnswer(i -> identityStore.stream()
                .filter(x -> x.getAccountId().equals(i.getArgument(0)) && x.getProvider() == i.getArgument(1)).findFirst());
        when(identities.findAllByAccountId(any())).thenAnswer(i -> identityStore.stream()
                .filter(x -> x.getAccountId().equals(i.getArgument(0))).toList());
        doAnswer(i -> identityStore.remove((AccountIdentity) i.getArgument(0))).when(identities).delete(any(AccountIdentity.class));
        doAnswer(i -> {
            Iterable<AccountIdentity> all = i.getArgument(0);
            all.forEach(identityStore::remove);
            return null;
        }).when(identities).deleteAll(any());

        tokens = mock(AccountTokenService.class);
        appAuthService = mock(AppAuthService.class);
        profileService = mock(ProfileService.class);
        SteamWebAPIService steam = mock(SteamWebAPIService.class);
        Player player = new Player();
        player.setPersonaname("Felix");
        when(steam.getUserBySteamId(any())).thenReturn(player);

        service = new AccountService(accounts, identities, tokens, appAuthService, profileService, steam,
                Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    }

    private Account appleAccount() {
        Account account = new Account(UUID.randomUUID(), null, Instant.EPOCH);
        accountStore.put(account.getId(), account);
        identityStore.add(new AccountIdentity(account.getId(), AccountIdentity.Provider.APPLE, "apple-sub", Instant.EPOCH));
        return account;
    }

    @Test
    void findOrCreateForSteam_createsOnce_withPersonaName() {
        Account first = service.findOrCreateForSteam(STEAM_ID);
        Account second = service.findOrCreateForSteam(STEAM_ID);

        assertEquals(first.getId(), second.getId());
        assertEquals("Felix", first.getDisplayName());
        assertEquals(1, accountStore.size());
        assertEquals(Optional.of(STEAM_ID), service.steamIdOf(first.getId()));
    }

    @Test
    void linkSteam_toAccountWithoutSteam_links() {
        Account apple = appleAccount();

        assertEquals(AccountService.LinkResult.LINKED, service.linkSteam(apple.getId(), STEAM_ID));
        assertEquals(Optional.of(STEAM_ID), service.steamIdOf(apple.getId()));
        assertEquals("Felix", apple.getDisplayName());
    }

    @Test
    void linkSteam_sameAccountTwice_isAlreadyLinked() {
        Account steam = service.findOrCreateForSteam(STEAM_ID);

        assertEquals(AccountService.LinkResult.ALREADY_LINKED, service.linkSteam(steam.getId(), STEAM_ID));
    }

    @Test
    void linkSteam_heldBySteamOnlyAccount_mergesAndDeletesIt() {
        Account steamOnly = service.findOrCreateForSteam(STEAM_ID);
        Account apple = appleAccount();

        assertEquals(AccountService.LinkResult.MERGED, service.linkSteam(apple.getId(), STEAM_ID));
        assertEquals(Optional.of(STEAM_ID), service.steamIdOf(apple.getId()));
        assertFalse(accountStore.containsKey(steamOnly.getId()));
        verify(tokens).deleteAll(steamOnly.getId());
    }

    @Test
    void linkSteam_heldByAccountWithOtherSignIns_conflicts() {
        Account other = appleAccount();
        identityStore.add(new AccountIdentity(other.getId(), AccountIdentity.Provider.STEAM, STEAM_ID, Instant.EPOCH));
        Account mine = new Account(UUID.randomUUID(), null, Instant.EPOCH);
        accountStore.put(mine.getId(), mine);
        identityStore.add(new AccountIdentity(mine.getId(), AccountIdentity.Provider.GOOGLE, "g", Instant.EPOCH));

        assertEquals(AccountService.LinkResult.CONFLICT, service.linkSteam(mine.getId(), STEAM_ID));
        assertEquals(Optional.of(STEAM_ID), service.steamIdOf(other.getId()));
        assertTrue(service.steamIdOf(mine.getId()).isEmpty());
    }

    @Test
    void unlink_refusesLastIdentity_andRemovesOthers() {
        Account steam = service.findOrCreateForSteam(STEAM_ID);
        assertEquals(AccountService.UnlinkResult.LAST_IDENTITY, service.unlink(steam.getId(), AccountIdentity.Provider.STEAM));
        assertEquals(AccountService.UnlinkResult.NOT_LINKED, service.unlink(steam.getId(), AccountIdentity.Provider.APPLE));

        identityStore.add(new AccountIdentity(steam.getId(), AccountIdentity.Provider.APPLE, "a", Instant.EPOCH));
        assertEquals(AccountService.UnlinkResult.UNLINKED, service.unlink(steam.getId(), AccountIdentity.Provider.STEAM));
        assertTrue(service.steamIdOf(steam.getId()).isEmpty());
    }

    @Test
    void delete_stopsTrackingDeletesDataAndEverything() {
        Account steam = service.findOrCreateForSteam(STEAM_ID);
        when(profileService.isProfileClaimed(STEAM_ID)).thenReturn(true);

        service.delete(steam.getId());

        verify(profileService).stopTrackingAndDeleteData(STEAM_ID);
        verify(profileService).unclaimProfile(STEAM_ID);
        verify(appAuthService).revokeAllForSteamId(STEAM_ID);
        verify(tokens).deleteAll(steam.getId());
        assertTrue(accountStore.isEmpty());
        assertTrue(identityStore.isEmpty());
    }

    @Test
    void delete_withoutSteam_touchesNoProfile() {
        Account apple = appleAccount();

        service.delete(apple.getId());

        verify(profileService, never()).stopTrackingAndDeleteData(any());
        assertTrue(accountStore.isEmpty());
    }
}
