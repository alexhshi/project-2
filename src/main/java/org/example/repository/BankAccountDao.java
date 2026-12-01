package org.example.repository;

import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Keeps BankingService independent of Spring Data queries and mockable in service tests.
 * JpaBankAccountDao handles persistence/concurrency; caller authorization belongs to the service.
 */
public interface BankAccountDao {
    BankAccountEntity create(long userId);

    BankAccountEntity createJoint(long applicantId, long jointOwnerId);

    /** Checks the ownership join table, including joint owners rather than only the original applicant. */
    boolean isOwner(long accountId, long userId);

    List<String> findOwnerUsernames(long accountId);

    Optional<BankAccountEntity> findById(long id);

    /** Lists accounts held by this customer, including joint accounts, ordered by account ID. */
    List<BankAccountEntity> findByUserId(long userId);

    List<BankAccountEntity> findPending();

    BankAccountEntity updateStatus(long accountId, AccountStatus status);

    BankAccountEntity deposit(long accountId, BigDecimal amount);

    BankAccountEntity withdraw(long accountId, BigDecimal amount);

    /** Moves funds between distinct approved accounts; both balance updates succeed or roll back together. */
    void transfer(long fromAccountId, long toAccountId, BigDecimal amount);
}
