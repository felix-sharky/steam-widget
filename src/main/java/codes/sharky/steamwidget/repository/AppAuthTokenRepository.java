package codes.sharky.steamwidget.repository;

import codes.sharky.steamwidget.entity.AppAuthToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface AppAuthTokenRepository extends JpaRepository<AppAuthToken, Long> {

    @Query("select t from AppAuthToken t where t.type = :type and t.hash = :hash")
    Optional<AppAuthToken> findByTypeAndHash(@Param("type") AppAuthToken.Type type, @Param("hash") String hash);

    @Transactional
    @Modifying
    @Query("update AppAuthToken t set t.revokedAt = :now where t.steam64id = :steamId and t.revokedAt is null")
    int revokeAllForSteamId(@Param("steamId") String steamId, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("delete from AppAuthToken t where t.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") Instant cutoff);
}
