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
import java.util.UUID;

/**
 * A sign-in secret for an {@link Account}. {@link Kind#WEB} backs the browser's remember-me cookie,
 * {@link Kind#APP} is a native app's bearer token, and {@link Kind#LINK_TICKET} is a short-lived,
 * single-use ticket that lets the app open the Steam linking flow in a browser. Only SHA-256 hashes
 * of the secrets are stored.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "account_token", indexes = {
        @Index(name = "idx_account_token_hash", columnList = "kind,hash", unique = true),
        @Index(name = "idx_account_token_account", columnList = "account_id")
})
public class AccountToken {

    public enum Kind { WEB, APP, LINK_TICKET }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private Kind kind;

    @Column(name = "hash", nullable = false)
    private String hash;

    @Column(name = "label")
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public AccountToken(UUID accountId, Kind kind, String hash, String label, Instant createdAt, Instant expiresAt) {
        this.accountId = accountId;
        this.kind = kind;
        this.hash = hash;
        this.label = label;
        this.createdAt = createdAt;
        this.lastUsedAt = createdAt;
        this.expiresAt = expiresAt;
    }
}
