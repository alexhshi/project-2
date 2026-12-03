package org.example.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.example.exception.ValidationException;
import org.example.exception.ForbiddenException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountRepository;
import org.example.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * Applies caller permissions and banking rules using Spring Data repositories directly.
 * Write transactions lock and refresh current account state before changing balances or decisions.
 * Admins can manage every account; customers remain limited to their owned accounts.
 */
@Service
@Transactional(readOnly = true)
public class BankingService {

    // Matches the database column NUMERIC(19, 2).
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");

    private final UserRepository users;
    private final BankAccountRepository accounts;
    private final EntityManager entityManager;

    public BankingService(UserRepository users, BankAccountRepository accounts, EntityManager entityManager) {
        this.users = users;
        this.accounts = accounts;
        this.entityManager = entityManager;
    }

    @Transactional
    public BankAccountEntity applyForAccount(UserEntity customer) {
        requireRole(customer, Role.CUSTOMER);

        return accounts.saveAndFlush(new BankAccountEntity(customerById(customer.getId())));
    }

    private void requireRole(UserEntity user, Role expected) {

        if (user == null || user.getId() <= 0 || user.getRole() != expected) {
            throw new ValidationException(expected == Role.CUSTOMER
                    ? "A customer login is required." : "An employee login is required.");
        }
    }

    private UserEntity customerById(long id) {
        return users.findById(id).filter(user -> user.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new ValidationException("The account owner must be a registered customer."));
    }

    @Transactional
    public BankAccountEntity applyForJointAccount(UserEntity customer, String jointOwnerUsername) {
        requireRole(customer, Role.CUSTOMER);

        String username = jointOwnerUsername == null ? ""
                : jointOwnerUsername.trim().toLowerCase(Locale.ROOT);

        if (!username.matches("[a-z0-9_.-]{3,50}")) {
            throw new ValidationException("Enter the joint owner's registered username (3-50 characters).");
        }

        UserEntity jointOwner = users.findByUsername(username)
                .orElseThrow(() -> new ValidationException("That joint owner was not found. They must register first."));

        if (jointOwner.getId() <= 0 || jointOwner.getRole() != Role.CUSTOMER) {
            throw new ValidationException("The joint owner must be a registered customer.");
        }

        if (jointOwner.getId() == customer.getId()) {
            throw new ValidationException("A joint account requires two different customers.");
        }

        BankAccountEntity account = new BankAccountEntity(customerById(customer.getId()));
        account.addOwner(jointOwner);
        return accounts.saveAndFlush(account);
    }

    public List<BankAccountEntity> getMyAccounts(UserEntity customer) {
        requireCustomerOrAdmin(customer);

        if (customer.getRole() == Role.ADMIN) {
            return accounts.findAllByOrderByIdAsc();
        }

        return accounts.findOwnedByUserId(customer.getId());
    }

    public List<String> getAccountOwnerUsernames(UserEntity actor, long accountId) {

        BankAccountEntity account = getAccount(actor, accountId);
        return accounts.findOwnerUsernames(account.getId());
    }

    /** Staff may read any account; customers must be linked through the ownership table. */
    public BankAccountEntity getAccount(UserEntity actor, long accountId) {

        if (actor == null || actor.getId() <= 0
                || (actor.getRole() != Role.CUSTOMER && actor.getRole() != Role.EMPLOYEE
                && actor.getRole() != Role.ADMIN)) {
            throw new ValidationException("A customer, employee or admin login is required.");
        }

        BankAccountEntity account = findAccount(accountId);

        if (actor.getRole() == Role.CUSTOMER && !accounts.isOwner(account.getId(), actor.getId())) {
            throw new ValidationException("You can only view your own accounts.");
        }
        return account;
    }

    private BankAccountEntity findAccount(long accountId) {
        if (accountId <= 0) {
            throw new ValidationException("Account ID must be a positive number.");
        }

        return accounts.findById(accountId)
                .orElseThrow(() -> new ValidationException("Account not found."));
    }

    @Transactional
    public BankAccountEntity deposit(UserEntity customer, long accountId, BigDecimal amount) {
        requireCustomerOrAdmin(customer);

        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = ownedApprovedAccount(customer, accountId);

        BigDecimal balance = account.getBalance().add(money);
        checkBalanceLimit(balance);
        account.setBalance(balance);
        return account;
    }

    private BigDecimal validateAmount(BigDecimal amount) {

        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException("Amount must be greater than zero.");
        }

        if (amount.scale() > 2) {
            throw new ValidationException("Amount must have at most two decimal places.");
        }
        if (amount.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("Amount exceeds the supported account balance.");
        }

        return amount.setScale(2);
    }

    private BankAccountEntity ownedApprovedAccount(UserEntity customer, long accountId) {
        BankAccountEntity account = lockedAccount(accountId);

        // Ownership includes joint holders, not only the original applicant.
        if (customer.getRole() != Role.ADMIN && !accounts.isOwner(accountId, customer.getId())) {
            throw new ValidationException("You can only change your own accounts.");
        }
        requireApproved(account);
        return account;
    }

    private BankAccountEntity lockedAccount(long accountId) {
        if (accountId <= 0) {
            throw new ValidationException("Account ID must be a positive number.");
        }
        BankAccountEntity account = accounts.findLockedById(accountId)
                .orElseThrow(() -> new ValidationException("Account not found."));
        // An earlier read in this transaction may be cached; refresh under the lock before checking funds/status.
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    private void requireApproved(BankAccountEntity account) {
        if (account.getStatus() != AccountStatus.APPROVED) {
            throw new ValidationException("Transactions require an approved account.");
        }
    }

    private void checkBalanceLimit(BigDecimal balance) {
        if (balance.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("The resulting balance would exceed the account limit.");
        }
    }

    @Transactional
    public BankAccountEntity withdraw(UserEntity customer, long accountId, BigDecimal amount) {
        requireCustomerOrAdmin(customer);
        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = ownedApprovedAccount(customer, accountId);

        checkFunds(account, money);
        account.setBalance(account.getBalance().subtract(money));
        return account;
    }

    private void checkFunds(BankAccountEntity account, BigDecimal amount) {

        if (account.getBalance().compareTo(amount) < 0) {
            throw new ValidationException("Insufficient funds.");
        }
    }

    @Transactional
    public void transfer(UserEntity customer, long fromAccountId, long toAccountId, BigDecimal amount) {
        requireCustomerOrAdmin(customer);
        BigDecimal money = validateAmount(amount);

        if (fromAccountId == toAccountId) {
            throw new ValidationException("Choose two different accounts for a transfer.");
        }

        // Lock in ID order regardless of transfer direction so opposite transfers cannot deadlock each other.
        BankAccountEntity lower = lockedAccount(Math.min(fromAccountId, toAccountId));
        BankAccountEntity upper = lockedAccount(Math.max(fromAccountId, toAccountId));
        BankAccountEntity source = lower.getId() == fromAccountId ? lower : upper;
        BankAccountEntity destination = lower.getId() == toAccountId ? lower : upper;
        // Only the source must belong to the sender; the destination may belong to another customer.
        if (customer.getRole() != Role.ADMIN && !accounts.isOwner(fromAccountId, customer.getId())) {
            throw new ValidationException("You can only change your own accounts.");
        }
        requireApproved(source);
        requireApproved(destination);
        checkFunds(source, money);
        BigDecimal destinationBalance = destination.getBalance().add(money);
        checkBalanceLimit(destinationBalance);
        source.setBalance(source.getBalance().subtract(money));
        destination.setBalance(destinationBalance);
        // JPA flushes both managed entities in this transaction; either both balances commit or both roll back.
    }

    public List<UserEntity> getCustomers(UserEntity employee) {
        requireStaff(employee);
        return users.findAllByRoleOrderByIdAsc(Role.CUSTOMER);
    }

    public List<BankAccountEntity> getCustomerAccounts(UserEntity employee, long customerId) {
        requireStaff(employee);

        UserEntity customer = users.findById(customerId)
                .orElseThrow(() -> new ValidationException("Customer not found."));
        if (customer.getRole() != Role.CUSTOMER) {
            throw new ValidationException("That user is not a customer.");
        }

        return accounts.findOwnedByUserId(customerId);
    }

    public List<BankAccountEntity> getPendingApplications(UserEntity employee) {
        requireStaff(employee);
        return accounts.findAllByStatusOrderByIdAsc(AccountStatus.PENDING);
    }

    @Transactional
    public BankAccountEntity reviewApplication(UserEntity employee, long accountId, boolean approve) {
        requireStaff(employee);
        BankAccountEntity account = lockedAccount(accountId);

        if (account.getStatus() != AccountStatus.PENDING) {
            throw new ValidationException("Only pending applications can be reviewed.");
        }

        account.setStatus(approve ? AccountStatus.APPROVED : AccountStatus.DENIED);
        return account;
    }

    /**
     * Retains the row and ownership history. The procedure runs in this same transaction and
     * checks the locked balance again. Refresh avoids returning the pre-procedure JPA state.
     */
    @Transactional
    public BankAccountEntity closeAccount(UserEntity admin, long accountId) {
        if (admin == null || admin.getId() <= 0 || admin.getRole() != Role.ADMIN) {
            throw new ForbiddenException("An admin login is required to close an account.");
        }
        BankAccountEntity account = lockedAccount(accountId);
        if (account.getBalance().signum() != 0) {
            throw new ValidationException("An account must have a zero balance before closure.");
        }
        accounts.closeAccount(accountId);
        entityManager.refresh(account, LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    private void requireCustomerOrAdmin(UserEntity actor) {
        if (actor == null || actor.getId() <= 0
                || (actor.getRole() != Role.CUSTOMER && actor.getRole() != Role.ADMIN)) {
            throw new ValidationException("A customer or admin login is required.");
        }
    }

    private void requireStaff(UserEntity actor) {
        if (actor == null || actor.getId() <= 0 || actor.getRole() == null || !actor.getRole().isStaff()) {
            throw new ValidationException("An employee or admin login is required.");
        }
    }
}
