package codes.sharky.steamwidget.repository;

import codes.sharky.steamwidget.entity.AccountIdentity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountIdentityRepository extends JpaRepository<AccountIdentity, Long> {

    Optional<AccountIdentity> findByProviderAndSubject(AccountIdentity.Provider provider, String subject);

    Optional<AccountIdentity> findByAccountIdAndProvider(UUID accountId, AccountIdentity.Provider provider);

    List<AccountIdentity> findAllByAccountId(UUID accountId);
}
