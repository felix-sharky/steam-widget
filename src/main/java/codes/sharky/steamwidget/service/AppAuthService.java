package codes.sharky.steamwidget.service;

import codes.sharky.steamwidget.entity.AppAuthToken;
import codes.sharky.steamwidget.repository.AppAuthTokenRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Issues and verifies the credentials used by the native apps: a one-time login code (returned
 * through a deep link after Steam OpenID succeeds) and the bearer token it is exchanged for.
 */
@Service
public class AppAuthService {

    static final Duration CODE_TTL = Duration.ofMinutes(2);
    static final Duration TOKEN_TTL = Duration.ofDays(90);

    private final AppAuthTokenRepository repository;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public AppAuthService(AppAuthTokenRepository repository) {
        this(repository, Clock.systemUTC());
    }

    AppAuthService(AppAuthTokenRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public record IssuedToken(String token, String steamId, Instant expiresAt) {
    }

    /** Creates a single-use code valid for two minutes for the given authenticated Steam ID. */
    public String issueCode(String steamId) {
        String code = newSecret();
        Instant now = clock.instant();
        repository.save(new AppAuthToken(AppAuthToken.Type.CODE, hash(code), steamId, now, now.plus(CODE_TTL)));
        return code;
    }

    /** Consumes a login code and, if it was valid and unused, returns a fresh bearer token. */
    public Optional<IssuedToken> exchange(String code) {
        return consumeCode(code).map(steamId -> {
            Instant now = clock.instant();
            String token = newSecret();
            Instant expiresAt = now.plus(TOKEN_TTL);
            repository.save(new AppAuthToken(AppAuthToken.Type.TOKEN, hash(token), steamId, now, expiresAt));
            return new IssuedToken(token, steamId, expiresAt);
        });
    }

    /** Consumes a login code and returns the Steam ID it was issued for, if it was valid and unused. */
    public Optional<String> consumeCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        Optional<AppAuthToken> stored = repository.findByTypeAndHash(AppAuthToken.Type.CODE, hash(code));
        if (stored.isEmpty()) {
            return Optional.empty();
        }
        AppAuthToken codeRow = stored.get();
        repository.delete(codeRow); // single use, whether or not it turns out to be expired
        if (!codeRow.getExpiresAt().isAfter(clock.instant())) {
            return Optional.empty();
        }
        return Optional.of(codeRow.getSteam64id());
    }

    /** Revokes every pre-account bearer token of a Steam ID (used when its account is deleted). */
    public int revokeAllForSteamId(String steamId) {
        return repository.revokeAllForSteamId(steamId, clock.instant());
    }

    /** Returns the Steam ID a bearer token belongs to, if it is known, unexpired and not revoked. */
    public Optional<String> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        return repository.findByTypeAndHash(AppAuthToken.Type.TOKEN, hash(token))
                .filter(t -> t.getRevokedAt() == null)
                .filter(t -> t.getExpiresAt().isAfter(clock.instant()))
                .map(AppAuthToken::getSteam64id);
    }

    /** Revokes a bearer token; unknown tokens are ignored. */
    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        repository.findByTypeAndHash(AppAuthToken.Type.TOKEN, hash(token)).ifPresent(t -> {
            t.setRevokedAt(clock.instant());
            repository.save(t);
        });
    }

    /** Deletes expired codes and tokens. */
    public int purgeExpired() {
        return repository.deleteExpiredBefore(clock.instant());
    }

    private String newSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String secret) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(secret.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
