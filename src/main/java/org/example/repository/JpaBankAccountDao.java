package org.example.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.example.entity.BankAccountEntity;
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

/**
 * Rechecks mutable account state under row locks after BankingService authorizes the caller.
 * This protects against balances/statuses changing between the service's checks and the write.
 * Write methods join the surrounding service transaction, or start one when called independently.
 */
@Repository
@Transactional(readOnly = true)
public class JpaBankAccountDao implements BankAccountDao {
    // Largest amount supported by the existing NUMERIC(19, 2) balance column.
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");
    private final BankAccountRepository accounts;
    private final UserRepository users;
    private final EntityManager entityManager;

    public JpaBankAccountDao(BankAccountRepository accounts, UserRepository users, EntityManager entityManager) {
        this.accounts = accounts;
        this.users = users;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public BankAccountEntity create(long userId) {
        return accounts.saveAndFlush(new BankAccountEntity(customer(userId)));
    }

    @Override
    @Transactional
    public BankAccountEntity createJoint(long applicantId, long jointOwnerId) {
        if (applicantId == jointOwnerId) {
            throw new ValidationException("A joint account requires two different customers.");
        }
        BankAccountEntity account = new BankAccountEntity(customer(applicantId));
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
    public Optional<BankAccountEntity> findById(long id) {
        return accounts.findById(id);
    }

    @Override
    public List<BankAccountEntity> findByUserId(long userId) {
        return accounts.findOwnedByUserId(userId);
    }

    @Override
    public List<BankAccountEntity> findPending() {
        return accounts.findAllByStatusOrderByIdAsc(AccountStatus.PENDING);
    }

    /** Rechecks PENDING while holding the row lock so simultaneous reviews cannot both succeed. */
    @Override
    @Transactional
    public BankAccountEntity updateStatus(long accountId, AccountStatus status) {
        if (status != AccountStatus.APPROVED && status != AccountStatus.DENIED) {
            throw new ValidationException("An application must be approved or denied.");
        }
        BankAccountEntity account = lockedAccount(accountId);
        if (account.getStatus() != AccountStatus.PENDING) {
            throw new ValidationException("That account application has already been reviewed.");
        }
        account.setStatus(status);
        return account;
    }

    @Override
    @Transactional
    public BankAccountEntity deposit(long accountId, BigDecimal amount) {
        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = lockedAccount(accountId);
        requireApproved(account);
        BigDecimal balance = account.getBalance().add(money);
        checkBalanceLimit(balance);
        account.setBalance(balance);
        return account;
    }

    @Override
    @Transactional
    public BankAccountEntity withdraw(long accountId, BigDecimal amount) {
        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = lockedAccount(accountId);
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
        // Always lock the lower ID first to avoid a deadlock between transfers in opposite directions.
        BankAccountEntity lower = lockedAccount(Math.min(fromAccountId, toAccountId));
        BankAccountEntity upper = lockedAccount(Math.max(fromAccountId, toAccountId));
        BankAccountEntity source = lower.getId() == fromAccountId ? lower : upper;
        BankAccountEntity destination = lower.getId() == toAccountId ? lower : upper;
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

    private BankAccountEntity lockedAccount(long id) {
        BankAccountEntity account = accounts.findLockedById(id)
                .orElseThrow(() -> new ValidationException("Account " + id + " was not found."));
        // A service may have read this entity earlier. Refresh after locking to use the latest balance/status.
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    private static void requireApproved(BankAccountEntity account) {
        if (account.getStatus() != AccountStatus.APPROVED) {
            throw new ValidationException("Only approved accounts can receive or send funds.");
        }
    }

    private static void checkFunds(BankAccountEntity account, BigDecimal amount) {
        if (account.getBalance().compareTo(amount) < 0) {
            throw new ValidationException("Insufficient funds.");
        }
    }

    private static void checkBalanceLimit(BigDecimal balance) {
        if (balance.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("The resulting balance exceeds the account balance limit.");
        }
    }

    /** Accepts additional decimal places only when reducing to cents requires no rounding. */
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
