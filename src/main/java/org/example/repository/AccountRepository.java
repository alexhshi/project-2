package org.example.repository;

import jakarta.persistence.LockModeType;
import org.example.entity.AccountEntity;
import org.example.entity.AccountStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Spring Data JPA uses the datasource configured in application.yml. */
public interface AccountRepository extends JpaRepository<AccountEntity, Long> {
    @Query("select a from AccountEntity a join a.owners owner where owner.id = :userId order by a.id")
    List<AccountEntity> findOwnedByUserId(@Param("userId") long userId);

    @Query("select count(a) > 0 from AccountEntity a join a.owners owner "
            + "where a.id = :accountId and owner.id = :userId")
    boolean isOwner(@Param("accountId") long accountId, @Param("userId") long userId);

    @Query("select owner.username from AccountEntity a join a.owners owner "
            + "where a.id = :accountId order by owner.username")
    List<String> findOwnerUsernames(@Param("accountId") long accountId);

    List<AccountEntity> findAllByStatusOrderByIdAsc(AccountStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccountEntity a where a.id = :id")
    Optional<AccountEntity> findLockedById(@Param("id") long id);
}
