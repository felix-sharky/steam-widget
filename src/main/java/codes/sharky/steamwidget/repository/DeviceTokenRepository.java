package codes.sharky.steamwidget.repository;

import codes.sharky.steamwidget.entity.DeviceToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeviceTokenRepository extends JpaRepository<DeviceToken, String> {

    List<DeviceToken> findBySteam64id(String steam64id);
}
