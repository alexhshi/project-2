package org.example.repository;

import org.example.entity.AccountEntity;
import org.example.entity.AccountStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/** Defines account persistence, ownership lookups, application decisions, and money operations. */
public interface AccountDao {
    AccountEntity create(long userId);

    AccountEntity createJoint(long applicantId, long jointOwnerId);

    boolean isOwner(long accountId, long userId);

    List<String> findOwnerUsernames(long accountId);

    Optional<AccountEntity> findById(long id);

    List<AccountEntity> findByUserId(long userId);

    List<AccountEntity> findPending();

    AccountEntity updateStatus(long accountId, AccountStatus status);

    AccountEntity deposit(long accountId, BigDecimal amount);

    AccountEntity withdraw(long accountId, BigDecimal amount);

    void transfer(long fromAccountId, long toAccountId, BigDecimal amount);
}
