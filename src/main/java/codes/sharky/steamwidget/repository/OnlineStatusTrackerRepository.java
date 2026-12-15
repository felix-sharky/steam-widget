package codes.sharky.steamwidget.repository;

import codes.sharky.steamwidget.entity.OnlineStatusTracker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OnlineStatusTrackerRepository extends JpaRepository<OnlineStatusTracker, Long> {

    Optional<OnlineStatusTracker> findFirstBySteam64idOrderByDatetimeDesc(String steam64id);

    Optional<OnlineStatusTracker> findFirstBySteam64idAndDatetimeLessThanOrderByDatetimeDesc(String steam64id, LocalDateTime before);

    List<OnlineStatusTracker> findAllBySteam64idAndDatetimeGreaterThanEqualOrderByDatetimeAsc(String steam64id, LocalDateTime from);

    @Modifying
    @Transactional
    void deleteAllBySteam64id(String steam64id);
}
