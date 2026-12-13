package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.AccountToken;
import codes.sharky.steamwidget.repository.AccountTokenRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues, resolves and revokes the account sign-in secrets: the web remember-me token, the app
 * bearer token and the single-use Steam link ticket. Web and app tokens last 90 days and are
 * extended when used, so an active person stays signed in.
 */
@Service
public class AccountTokenService {

    static final Duration SIGN_IN_TTL = Duration.ofDays(90);
    static final Duration LINK_TICKET_TTL = Duration.ofMinutes(2);
    /** Expiry and last-used time are only written back when they are at least this stale. */
    static final Duration TOUCH_INTERVAL = Duration.ofHours(1);

    private final AccountTokenRepository repository;
    private final Clock clock;

    @Autowired
    public AccountTokenService(AccountTokenRepository repository) {
        this(repository, Clock.systemUTC());
    }

    AccountTokenService(AccountTokenRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public record Issued(String secret, AccountToken token) {
    }

    public Issued issue(UUID accountId, AccountToken.Kind kind, String label) {
        String secret = Secrets.newSecret();
        Instant now = clock.instant();
        Duration ttl = kind == AccountToken.Kind.LINK_TICKET ? LINK_TICKET_TTL : SIGN_IN_TTL;
        AccountToken token = repository.save(new AccountToken(accountId, kind, Secrets.hash(secret), truncate(label), now, now.plus(ttl)));
        return new Issued(secret, token);
    }

    /** Returns the live token for a secret, extending a web or app token's expiry on use. */
    public Optional<AccountToken> resolve(AccountToken.Kind kind, String secret) {
        if (secret == null || secret.isBlank() || kind == AccountToken.Kind.LINK_TICKET) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        return repository.findByKindAndHash(kind, Secrets.hash(secret))
                .filter(t -> isLive(t, now))
                .map(t -> touch(t, now));
    }

    /** Consumes a link ticket: it works once, and only within two minutes. */
    public Optional<UUID> consumeLinkTicket(String secret) {
        if (secret == null || secret.isBlank()) {
            return Optional.empty();
        }
        Optional<AccountToken> stored = repository.findByKindAndHash(AccountToken.Kind.LINK_TICKET, Secrets.hash(secret));
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        AccountToken ticket = stored.get();
        repository.delete(ticket);
        return isLive(ticket, clock.instant()) ? Optional.of(ticket.getAccountId()) : Optional.empty();
    }

    /** Swaps a web token for a fresh one (used when a remember-me cookie restores a session). */
    public Optional<Issued> rotate(AccountToken current) {
        revoke(current);
        return Optional.of(issue(current.getAccountId(), current.getKind(), current.getLabel()));
    }

    public void revoke(AccountToken token) {
        if (token.getRevokedAt() == null) {
            token.setRevokedAt(clock.instant());
            repository.save(token);
        }
    }

    public void revokeSecret(AccountToken.Kind kind, String secret) {
        if (secret == null || secret.isBlank()) {
            return;
        }
        repository.findByKindAndHash(kind, Secrets.hash(secret)).ifPresent(this::revoke);
    }

    /** Revokes one of the account's web or app tokens by id; false if it isn't theirs. */
    public boolean revokeById(UUID accountId, long tokenId) {
        Optional<AccountToken> token = repository.findById(tokenId)
                .filter(t -> t.getAccountId().equals(accountId))
                .filter(t -> t.getKind() != AccountToken.Kind.LINK_TICKET);
        token.ifPresent(this::revoke);
        return token.isPresent();
    }

    public void revokeAll(UUID accountId) {
        repository.revokeAllForAccount(accountId, clock.instant());
    }

    public void deleteAll(UUID accountId) {
        repository.deleteAllForAccount(accountId);
    }

    /** The account's live web and app tokens, most recently used first. */
    public List<AccountToken> activeSignIns(UUID accountId) {
        Instant now = clock.instant();
        return repository.findAllByAccountId(accountId).stream()
                .filter(t -> t.getKind() != AccountToken.Kind.LINK_TICKET)
                .filter(t -> isLive(t, now))
                .sorted(Comparator.comparing(AccountToken::getLastUsedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** Deletes tokens that expired or were revoked more than a day ago. */
    public int purgeExpired() {
        return repository.deleteExpiredBefore(clock.instant().minus(Duration.ofDays(1)));
    }

    private static boolean isLive(AccountToken token, Instant now) {
        return token.getRevokedAt() == null && token.getExpiresAt().isAfter(now);
    }

    private AccountToken touch(AccountToken token, Instant now) {
        Instant lastUsed = token.getLastUsedAt();
        if (lastUsed == null || lastUsed.isBefore(now.minus(TOUCH_INTERVAL))) {
            token.setLastUsedAt(now);
            token.setExpiresAt(now.plus(SIGN_IN_TTL));
            return repository.save(token);
        }
        return token;
    }

    private static String truncate(String label) {
        if (label == null) {
            return null;
        }
        return label.length() > 120 ? label.substring(0, 120) : label;
    }
}
