package org.example.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.example.entity.AccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ValidationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/** Preserves the banking service contract while Spring manages connections and transactions. */
@Repository
@Transactional(readOnly = true)
public class JpaAccountDao implements AccountDao {
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");
    private final AccountRepository accounts;
    private final UserRepository users;
    private final EntityManager entityManager;

    public JpaAccountDao(AccountRepository accounts, UserRepository users, EntityManager entityManager) {
        this.accounts = accounts;
        this.users = users;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public AccountEntity create(long userId) {
        return accounts.saveAndFlush(new AccountEntity(customer(userId)));
    }

    @Override
    @Transactional
    public AccountEntity createJoint(long applicantId, long jointOwnerId) {
        if (applicantId == jointOwnerId) {
            throw new ValidationException("A joint account requires two different customers.");
        }
        AccountEntity account = new AccountEntity(customer(applicantId));
        account.addOwner(customer(jointOwnerId));
        return accounts.saveAndFlush(account);
    }

    @Override
    public boolean isOwner(long accountId, long userId) {
        return accounts.isOwner(accountId, userId);
    }

    @Override
    public List<String> findOwnerUsernames(long accountId) {
        return accounts.findOwnerUsernames(accountId);
    }

    @Override
    public Optional<AccountEntity> findById(long id) {
        return accounts.findById(id);
    }

    @Override
    public List<AccountEntity> findByUserId(long userId) {
        return accounts.findOwnedByUserId(userId);
    }

    @Override
    public List<AccountEntity> findPending() {
        return accounts.findAllByStatusOrderByIdAsc(AccountStatus.PENDING);
    }

    @Override
    @Transactional
    public AccountEntity updateStatus(long accountId, AccountStatus status) {
        if (status != AccountStatus.APPROVED && status != AccountStatus.DENIED) {
            throw new ValidationException("An application must be approved or denied.");
        }
        AccountEntity account = lockedAccount(accountId);
        if (account.getStatus() != AccountStatus.PENDING) {
            throw new ValidationException("That account application has already been reviewed.");
        }
        account.setStatus(status);
        return account;
    }

    @Override
    @Transactional
    public AccountEntity deposit(long accountId, BigDecimal amount) {
        BigDecimal money = validateAmount(amount);
        AccountEntity account = lockedAccount(accountId);
        requireApproved(account);
        BigDecimal balance = account.getBalance().add(money);
        checkBalanceLimit(balance);
        account.setBalance(balance);
        return account;
    }

    @Override
    @Transactional
    public AccountEntity withdraw(long accountId, BigDecimal amount) {
        BigDecimal money = validateAmount(amount);
        AccountEntity account = lockedAccount(accountId);
        requireApproved(account);
        checkFunds(account, money);
        account.setBalance(account.getBalance().subtract(money));
        return account;
    }

    @Override
    @Transactional
    public void transfer(long fromAccountId, long toAccountId, BigDecimal amount) {
        BigDecimal money = validateAmount(amount);
        if (fromAccountId == toAccountId) {
            throw new ValidationException("Choose two different accounts for a transfer.");
        }
        // Consistent lock ordering prevents opposite transfers from locking each other out.
        AccountEntity lower = lockedAccount(Math.min(fromAccountId, toAccountId));
        AccountEntity upper = lockedAccount(Math.max(fromAccountId, toAccountId));
        AccountEntity source = lower.getId() == fromAccountId ? lower : upper;
        AccountEntity destination = lower.getId() == toAccountId ? lower : upper;
        requireApproved(source);
        requireApproved(destination);
        checkFunds(source, money);
        BigDecimal destinationBalance = destination.getBalance().add(money);
        checkBalanceLimit(destinationBalance);
        source.setBalance(source.getBalance().subtract(money));
        destination.setBalance(destinationBalance);
        // JPA saves both managed entities when this transaction commits; failures roll both back.
    }

    private UserEntity customer(long id) {
        return users.findById(id).filter(user -> user.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new ValidationException("The account owner must be a registered customer."));
    }

    private AccountEntity lockedAccount(long id) {
        AccountEntity account = accounts.findLockedById(id)
                .orElseThrow(() -> new ValidationException("Account " + id + " was not found."));
        // A service may have read this entity earlier. Refresh after locking to use the latest balance/status.
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    private static void requireApproved(AccountEntity account) {
        if (account.getStatus() != AccountStatus.APPROVED) {
            throw new ValidationException("Only approved accounts can receive or send funds.");
        }
    }

    private static void checkFunds(AccountEntity account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new ValidationException("Insufficient funds.");
        }
    }

    private static void checkBalanceLimit(BigDecimal balance) {
        if (balance.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("The resulting balance exceeds the account balance limit.");
        }
    }

    private static BigDecimal validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException("Amount must be greater than zero.");
        }
        if (amount.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("Amount exceeds the supported account balance.");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidationException("Amount must have no more than two decimal places.");
        }
    }
}
