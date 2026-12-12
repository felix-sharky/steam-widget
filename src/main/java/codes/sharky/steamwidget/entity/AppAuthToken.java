package codes.sharky.steamwidget.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A native-app login secret. Short-lived {@link Type#CODE} rows are handed to the app through a
 * deep link and exchanged exactly once for a long-lived {@link Type#TOKEN}. Only SHA-256 hashes
 * of the secrets are stored.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "app_auth_token", indexes = @Index(name = "idx_app_auth_token_hash", columnList = "type,hash", unique = true))
public class AppAuthToken {

    public enum Type { CODE, TOKEN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private Type type;

    @Column(name = "hash", nullable = false)
    private String hash;

    @Column(name = "steam64id", nullable = false)
    private String steam64id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public AppAuthToken(Type type, String hash, String steam64id, Instant createdAt, Instant expiresAt) {
        this.type = type;
        this.hash = hash;
        this.steam64id = steam64id;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }
}
