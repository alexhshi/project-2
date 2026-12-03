package org.example.repository;

import jakarta.persistence.LockModeType;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Ownership comes from the mapped owners collection, not just the original applicant's ID.
 * Queries use JPQL entity fields; BankingService enforces banking rules and transaction boundaries.
 */
public interface BankAccountRepository extends JpaRepository<BankAccountEntity, Long> {
    @Query("select a from BankAccountEntity a join a.owners owner where owner.id = :userId order by a.id")
    List<BankAccountEntity> findOwnedByUserId(@Param("userId") long userId);

    @Query("select count(a) > 0 from BankAccountEntity a join a.owners owner "
            + "where a.id = :accountId and owner.id = :userId")
    boolean isOwner(@Param("accountId") long accountId, @Param("userId") long userId);

    @Query("select owner.username from BankAccountEntity a join a.owners owner "
            + "where a.id = :accountId order by owner.username")
    List<String> findOwnerUsernames(@Param("accountId") long accountId);

    List<BankAccountEntity> findAllByStatusOrderByIdAsc(AccountStatus status);

    List<BankAccountEntity> findAllByOrderByIdAsc();

    /** Uses PostgreSQL CALL directly, without JDBC function/procedure escape-mode ambiguity. */
    @Modifying(flushAutomatically = true)
    @Query(value = "CALL close_bank_account(:accountId)", nativeQuery = true)
    void closeAccount(@Param("accountId") long accountId);

    /**
     * Locks the account row for a write until the surrounding transaction ends.
     * BankingService refreshes the entity after locking because it may already be cached in that transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from BankAccountEntity a where a.id = :id")
    Optional<BankAccountEntity> findLockedById(@Param("id") long id);
}
