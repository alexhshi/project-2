package org.example.service;

import org.example.exception.ValidationException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountDao;
import org.example.repository.UserDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * Applies caller permissions and banking rules before persistence. Write methods share their
 * transaction with the DAO, which rechecks mutable account state under row locks.
 * These inherited CUSTOMER/EMPLOYEE operations do not yet implement admin access to all accounts.
 */
@Service
@Transactional(readOnly = true)
public class BankingService {

    // Matches the database column NUMERIC(19, 2).
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");

    private final UserDao users;
    private final BankAccountDao accounts;

    public BankingService(UserDao users, BankAccountDao accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    @Transactional
    public BankAccountEntity applyForAccount(UserEntity customer) {
        requireRole(customer, Role.CUSTOMER);

        return accounts.create(customer.getId());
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

        return accounts.createJoint(customer.getId(), jointOwner.getId());
    }

    public List<BankAccountEntity> getMyAccounts(UserEntity customer) {
        requireRole(customer, Role.CUSTOMER);

        return accounts.findByUserId(customer.getId());
    }

    public List<String> getAccountOwnerUsernames(UserEntity actor, long accountId) {

        if (actor == null || actor.getId() <= 0
                || (actor.getRole() != Role.CUSTOMER && actor.getRole() != Role.EMPLOYEE)) {
            throw new ValidationException("A customer or employee login is required.");
        }

        BankAccountEntity account = findAccount(accountId);

        if (actor.getRole() == Role.CUSTOMER && !accounts.isOwner(account.getId(), actor.getId())) {
            throw new ValidationException("You can only view your own accounts.");
        }
        return accounts.findOwnerUsernames(accountId);
    }

    @Transactional
    public BankAccountEntity deposit(UserEntity customer, long accountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);

        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = ownedApprovedAccount(customer, accountId);

        checkBalanceLimit(account.getBalance().add(money));

        return accounts.deposit(accountId, money);
    }

    @Transactional
    public BankAccountEntity withdraw(UserEntity customer, long accountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);
        BigDecimal money = validateAmount(amount);
        BankAccountEntity account = ownedApprovedAccount(customer, accountId);

        checkFunds(account, money);
        return accounts.withdraw(accountId, money);
    }

    @Transactional
    public void transfer(UserEntity customer, long fromAccountId, long toAccountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);
        BigDecimal money = validateAmount(amount);

        if (fromAccountId == toAccountId) {
            throw new ValidationException("Choose two different accounts for a transfer.");
        }

        // Only the source must belong to the sender; the destination may belong to another customer.
        BankAccountEntity source = ownedApprovedAccount(customer, fromAccountId);
        BankAccountEntity destination = findAccount(toAccountId);
        requireApproved(destination);
        checkFunds(source, money);
        checkBalanceLimit(destination.getBalance().add(money));

        // The DAO rechecks balances/statuses under row locks and updates both accounts atomically.
        accounts.transfer(fromAccountId, toAccountId, money);
    }

    public List<UserEntity> getCustomers(UserEntity employee) {
        requireRole(employee, Role.EMPLOYEE);
        return users.findCustomers();
    }

    public List<BankAccountEntity> getCustomerAccounts(UserEntity employee, long customerId) {
        requireRole(employee, Role.EMPLOYEE);

        UserEntity customer = users.findById(customerId)
                .orElseThrow(() -> new ValidationException("Customer not found."));
        if (customer.getRole() != Role.CUSTOMER) {
            throw new ValidationException("That user is not a customer.");
        }

        return accounts.findByUserId(customerId);
    }

    public List<BankAccountEntity> getPendingApplications(UserEntity employee) {
        requireRole(employee, Role.EMPLOYEE);
        return accounts.findPending();
    }

    @Transactional
    public BankAccountEntity reviewApplication(UserEntity employee, long accountId, boolean approve) {
        requireRole(employee, Role.EMPLOYEE);
        BankAccountEntity account = findAccount(accountId);

        if (account.getStatus() != AccountStatus.PENDING) {
            throw new ValidationException("Only pending applications can be reviewed.");
        }

        return accounts.updateStatus(accountId, approve ? AccountStatus.APPROVED : AccountStatus.DENIED);
    }

    private void requireRole(UserEntity user, Role expected) {

        if (user == null || user.getId() <= 0 || user.getRole() != expected) {
            throw new ValidationException(expected == Role.CUSTOMER
                    ? "A customer login is required." : "An employee login is required.");
        }
    }

    private BankAccountEntity ownedApprovedAccount(UserEntity customer, long accountId) {
        BankAccountEntity account = findAccount(accountId);

        // Ownership includes joint holders, not only the original applicant.
        if (!accounts.isOwner(accountId, customer.getId())) {
            throw new ValidationException("You can only change your own accounts.");
        }
        requireApproved(account);
        return account;
    }

    private BankAccountEntity findAccount(long accountId) {
        if (accountId <= 0) {
            throw new ValidationException("Account ID must be a positive number.");
        }

        return accounts.findById(accountId)
                .orElseThrow(() -> new ValidationException("Account not found."));
    }

    private void requireApproved(BankAccountEntity account) {
        if (account.getStatus() != AccountStatus.APPROVED) {
            throw new ValidationException("Transactions require an approved account.");
        }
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

    private void checkFunds(BankAccountEntity account, BigDecimal amount) {

        if (account.getBalance().compareTo(amount) < 0) {
            throw new ValidationException("Insufficient funds.");
        }
    }

    private void checkBalanceLimit(BigDecimal balance) {
        if (balance.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("The resulting balance would exceed the account limit.");
        }
    }
}
