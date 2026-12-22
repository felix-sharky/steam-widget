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
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A way to sign in to an {@link Account}. A provider subject (for Steam: the Steam64 ID) belongs to
 * exactly one account, and an account has at most one identity per provider.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "account_identity",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_account_identity_subject", columnNames = {"provider", "subject"}),
                @UniqueConstraint(name = "uq_account_identity_provider", columnNames = {"account_id", "provider"})
        },
        indexes = @Index(name = "idx_account_identity_account", columnList = "account_id"))
public class AccountIdentity {

    public enum Provider { STEAM, APPLE, GOOGLE, DISCORD }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false)
    private Provider provider;

    @Column(name = "subject", nullable = false)
    private String subject;

    @Column(name = "email")
    private String email;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    public AccountIdentity(UUID accountId, Provider provider, String subject, Instant linkedAt) {
        this.accountId = accountId;
        this.provider = provider;
        this.subject = subject;
        this.linkedAt = linkedAt;
        this.lastUsedAt = linkedAt;
    }
}
