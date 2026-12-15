package codes.sharky.steamwidget.repository;

import codes.sharky.steamwidget.entity.AccountToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountTokenRepository extends JpaRepository<AccountToken, Long> {

    Optional<AccountToken> findByKindAndHash(AccountToken.Kind kind, String hash);

    List<AccountToken> findAllByAccountId(UUID accountId);

    @Transactional
    @Modifying
    @Query("update AccountToken t set t.revokedAt = :now where t.accountId = :accountId and t.revokedAt is null")
    int revokeAllForAccount(@Param("accountId") UUID accountId, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("delete from AccountToken t where t.accountId = :accountId")
    int deleteAllForAccount(@Param("accountId") UUID accountId);

    @Transactional
    @Modifying
    @Query("delete from AccountToken t where t.expiresAt < :cutoff or t.revokedAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
