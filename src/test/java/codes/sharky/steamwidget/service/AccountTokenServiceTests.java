package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.repository.AccountTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccountTokenServiceTests {

    private static final UUID ACCOUNT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final List<AccountToken> store = new ArrayList<>();
    private Instant now = Instant.parse("2026-12-13T10:00:00Z");
    private AccountTokenService service;

    @BeforeEach
    void setUp() {
        AccountTokenRepository repository = mock(AccountTokenRepository.class);
        when(repository.save(any(AccountToken.class))).thenAnswer(i -> {
            AccountToken t = i.getArgument(0);
            if (!store.contains(t)) {
                t.setId((long) store.size() + 1);
                store.add(t);
            }
            return t;
        });
        when(repository.findByKindAndHash(any(), any())).thenAnswer(i -> store.stream()
                .filter(t -> t.getKind() == i.getArgument(0) && t.getHash().equals(i.getArgument(1))).findFirst());
        when(repository.findById(any())).thenAnswer(i -> store.stream().filter(t -> t.getId().equals(i.getArgument(0))).findFirst());
        when(repository.findAllByAccountId(any())).thenAnswer(i -> store.stream().filter(t -> t.getAccountId().equals(i.getArgument(0))).toList());
        doAnswer(i -> store.remove((AccountToken) i.getArgument(0))).when(repository).delete(any(AccountToken.class));
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        service = new AccountTokenService(repository, clock);
    }

    @Test
    void appToken_resolves_andStoresOnlyAHash() {
        AccountTokenService.Issued issued = service.issue(ACCOUNT, AccountToken.Kind.APP, "Phone");

        assertNotEquals(issued.secret(), issued.token().getHash());
        assertEquals(Optional.of(ACCOUNT), service.resolve(AccountToken.Kind.APP, issued.secret()).map(AccountToken::getAccountId));
        assertTrue(service.resolve(AccountToken.Kind.WEB, issued.secret()).isEmpty());
    }

    @Test
    void token_isExtendedOnUse_andExpiresWhenIdle() {
        AccountTokenService.Issued issued = service.issue(ACCOUNT, AccountToken.Kind.WEB, null);
        now = now.plus(Duration.ofDays(60));
        assertTrue(service.resolve(AccountToken.Kind.WEB, issued.secret()).isPresent());
        now = now.plus(Duration.ofDays(60));
        assertTrue(service.resolve(AccountToken.Kind.WEB, issued.secret()).isPresent(), "extended to 90 days from last use");
        now = now.plus(Duration.ofDays(91));
        assertTrue(service.resolve(AccountToken.Kind.WEB, issued.secret()).isEmpty());
    }

    @Test
    void revokedToken_doesNotResolve() {
        AccountTokenService.Issued issued = service.issue(ACCOUNT, AccountToken.Kind.APP, null);
        service.revokeSecret(AccountToken.Kind.APP, issued.secret());

        assertTrue(service.resolve(AccountToken.Kind.APP, issued.secret()).isEmpty());
    }

    @Test
    void linkTicket_worksOnce_andOnlyForTwoMinutes() {
        AccountTokenService.Issued ticket = service.issue(ACCOUNT, AccountToken.Kind.LINK_TICKET, null);
        assertTrue(service.resolve(AccountToken.Kind.LINK_TICKET, ticket.secret()).isEmpty(), "tickets never sign in");
        assertEquals(Optional.of(ACCOUNT), service.consumeLinkTicket(ticket.secret()));
        assertTrue(service.consumeLinkTicket(ticket.secret()).isEmpty());

        AccountTokenService.Issued late = service.issue(ACCOUNT, AccountToken.Kind.LINK_TICKET, null);
        now = now.plus(Duration.ofMinutes(3));
        assertTrue(service.consumeLinkTicket(late.secret()).isEmpty());
    }

    @Test
    void revokeById_onlyForOwnSignIns() {
        AccountTokenService.Issued mine = service.issue(ACCOUNT, AccountToken.Kind.APP, null);
        AccountTokenService.Issued other = service.issue(UUID.randomUUID(), AccountToken.Kind.APP, null);

        assertFalse(service.revokeById(ACCOUNT, other.token().getId()));
        assertTrue(service.revokeById(ACCOUNT, mine.token().getId()));
        assertEquals(0, service.activeSignIns(ACCOUNT).size());
    }
}
