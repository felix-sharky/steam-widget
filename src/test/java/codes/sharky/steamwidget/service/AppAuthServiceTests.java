package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.AppAuthToken;
import codes.sharky.steamwidget.repository.AppAuthTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AppAuthServiceTests {

    private static final String STEAM_ID = "76561198000000001";

    private final List<AppAuthToken> store = new ArrayList<>();
    private MutableClock clock;
    private AppAuthService service;

    @BeforeEach
    void setUp() {
        AppAuthTokenRepository repository = mock(AppAuthTokenRepository.class);
        when(repository.save(any(AppAuthToken.class))).thenAnswer(invocation -> {
            AppAuthToken entity = invocation.getArgument(0);
            if (!store.contains(entity)) {
                store.add(entity);
            }
            return entity;
        });
        when(repository.findByTypeAndHash(any(), anyString())).thenAnswer(invocation -> store.stream()
                .filter(t -> t.getType() == invocation.getArgument(0) && t.getHash().equals(invocation.getArgument(1)))
                .findFirst());
        org.mockito.Mockito.doAnswer(invocation -> {
            store.remove((AppAuthToken) invocation.getArgument(0));
            return null;
        }).when(repository).delete(any(AppAuthToken.class));
        clock = new MutableClock(Instant.parse("2026-12-12T10:00:00Z"));
        service = new AppAuthService(repository, clock);
    }

    @Test
    void issueCode_isSingleUse() {
        String code = service.issueCode(STEAM_ID);

        assertTrue(service.exchange(code).isPresent());
        assertTrue(service.exchange(code).isEmpty());
    }

    @Test
    void exchange_returnsTokenOnce() {
        String code = service.issueCode(STEAM_ID);

        AppAuthService.IssuedToken issued = service.exchange(code).orElseThrow();

        assertEquals(STEAM_ID, issued.steamId());
        assertNotEquals(code, issued.token());
        assertEquals(Optional.of(STEAM_ID), service.resolve(issued.token()));
        assertEquals(clock.instant().plus(Duration.ofDays(90)), issued.expiresAt());
    }

    @Test
    void exchange_rejectsExpiredCode() {
        String code = service.issueCode(STEAM_ID);
        clock.advance(Duration.ofMinutes(2).plusSeconds(1));

        assertTrue(service.exchange(code).isEmpty());
    }

    @Test
    void resolve_rejectsRevokedToken() {
        String token = service.exchange(service.issueCode(STEAM_ID)).orElseThrow().token();

        service.revoke(token);

        assertTrue(service.resolve(token).isEmpty());
    }

    @Test
    void resolve_rejectsExpiredToken() {
        String token = service.exchange(service.issueCode(STEAM_ID)).orElseThrow().token();
        clock.advance(Duration.ofDays(91));

        assertTrue(service.resolve(token).isEmpty());
    }

    @Test
    void secretsAreStoredOnlyAsHashes() {
        String code = service.issueCode(STEAM_ID);
        String token = service.exchange(code).orElseThrow().token();

        assertFalse(store.stream().anyMatch(t -> t.getHash().equals(code) || t.getHash().equals(token)));
    }

    @Test
    void resolve_rejectsUnknownAndBlankTokens() {
        assertTrue(service.resolve("nope").isEmpty());
        assertTrue(service.resolve("").isEmpty());
        assertTrue(service.resolve(null).isEmpty());
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
