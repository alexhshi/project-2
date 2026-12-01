package org.example.service;

import org.example.exception.ValidationException;
import org.example.entity.AccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.AccountDao;
import org.example.repository.UserDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

/**
 * Service layer for customer and employee banking operations.
 * The controller supplies the logged-in user and requested action. This service
 * checks roles, ownership, account status, and monetary rules before calling DAOs.
 * Spring Data JPA repositories use Spring's configured datasource and transactions.
 */
@Service
@Transactional(readOnly = true)
public class BankingService {
    // Largest balance supported by the database's NUMERIC(19, 2) column.
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");

    // DAO interfaces let this service request stored data without writing SQL itself.
    private final UserDao users;
    private final AccountDao accounts;

    /** Spring supplies the JPA-backed repository implementations. */
    public BankingService(UserDao users, AccountDao accounts) {
        this.users = users;
        this.accounts = accounts;
    }

    /** Submits a single-owner application for the logged-in customer. */
    @Transactional
    public AccountEntity applyForAccount(UserEntity customer) {
        requireRole(customer, Role.CUSTOMER);
        // The DAO creates a PENDING account with zero balance and adds its ownership link.
        return accounts.create(customer.getId());
    }

    /** Submits a joint application with another customer who has already registered. */
    @Transactional
    public AccountEntity applyForJointAccount(UserEntity customer, String jointOwnerUsername) {
        requireRole(customer, Role.CUSTOMER);
        // Treat null as an empty name; otherwise trim and lowercase consistently.
        String username = jointOwnerUsername == null ? ""
                : jointOwnerUsername.trim().toLowerCase(Locale.ROOT);
        // Require 3-50 lowercase letters, digits, dots, underscores, or hyphens.
        if (!username.matches("[a-z0-9_.-]{3,50}")) {
            throw new ValidationException("Enter the joint owner's registered username (3-50 characters).");
        }
        // The DAO returns Optional: orElseThrow creates this error only if no user is found.
        UserEntity jointOwner = users.findByUsername(username)
                .orElseThrow(() -> new ValidationException("That joint owner was not found. They must register first."));
        // Employee logins cannot be added as customer account owners through this flow.
        if (jointOwner.getId() <= 0 || jointOwner.getRole() != Role.CUSTOMER) {
            throw new ValidationException("The joint owner must be a registered customer.");
        }
        // Two different usernames must resolve to two different customer IDs.
        if (jointOwner.getId() == customer.getId()) {
            throw new ValidationException("A joint account requires two different customers.");
        }
        // Supply user IDs, not account IDs. The DAO saves the account and both owner links together.
        return accounts.createJoint(customer.getId(), jointOwner.getId());
    }

    /** Lists all accounts owned by this customer, including pending and joint accounts. */
    public List<AccountEntity> getMyAccounts(UserEntity customer) {
        requireRole(customer, Role.CUSTOMER);
        // The repository looks in bank_account_owners, including shared account membership.
        return accounts.findByUserId(customer.getId());
    }

    /** Returns owner names for an account the logged-in user is permitted to view. */
    public List<String> getAccountOwnerUsernames(UserEntity actor, long accountId) {
        // Both employees and customers may use account displays, but a valid user is required.
        if (actor == null || actor.getId() <= 0
                || (actor.getRole() != Role.CUSTOMER && actor.getRole() != Role.EMPLOYEE)) {
            throw new ValidationException("A customer or employee login is required.");
        }
        // Verify the account exists before requesting its owners.
        AccountEntity account = findAccount(accountId);
        // Customers must own the account. Employees may view owners without owning it themselves.
        if (actor.getRole() == Role.CUSTOMER && !accounts.isOwner(account.getId(), actor.getId())) {
            throw new ValidationException("You can only view your own accounts.");
        }
        return accounts.findOwnerUsernames(accountId);
    }

    /** Deposits money into an approved account owned by the customer. */
    @Transactional
    public AccountEntity deposit(UserEntity customer, long accountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);
        // money stays in dollars, represented with two decimal places; it is not integer cents.
        BigDecimal money = validateAmount(amount);
        AccountEntity account = ownedApprovedAccount(customer, accountId);
        // Reject a deposit that would exceed the supported maximum balance.
        checkBalanceLimit(account.getBalance().add(money));
        // The repository locks/reloads the row, rechecks its current state, and saves the deposit.
        return accounts.deposit(accountId, money);
    }

    /** Withdraws money from an approved account without exceeding its available balance. */
    @Transactional
    public AccountEntity withdraw(UserEntity customer, long accountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);
        BigDecimal money = validateAmount(amount);
        AccountEntity account = ownedApprovedAccount(customer, accountId);
        // Fail before requesting a write if this balance cannot cover the withdrawal.
        checkFunds(account, money);
        return accounts.withdraw(accountId, money);
    }

    /** Transfers money from the customer's approved account to another approved account. */
    @Transactional
    public void transfer(UserEntity customer, long fromAccountId, long toAccountId, BigDecimal amount) {
        requireRole(customer, Role.CUSTOMER);
        BigDecimal money = validateAmount(amount);
        // Sending money back to the same account is not a valid transfer here.
        if (fromAccountId == toAccountId) {
            throw new ValidationException("Choose two different accounts for a transfer.");
        }
        // The sender must own the source; the destination may belong to a different customer.
        AccountEntity source = ownedApprovedAccount(customer, fromAccountId);
        AccountEntity destination = findAccount(toAccountId);
        requireApproved(destination);
        checkFunds(source, money);
        checkBalanceLimit(destination.getBalance().add(money));
        // Service checks use the records just loaded. The repository rechecks mutable values
        // under row locks and commits both balance changes together, or rolls them back.
        accounts.transfer(fromAccountId, toAccountId, money);
    }

    /** Loads customer users for the employee's personal-information view. */
    public List<UserEntity> getCustomers(UserEntity employee) {
        requireRole(employee, Role.EMPLOYEE);
        return users.findCustomers();
    }

    /** Lets an employee view a customer's accounts, statuses, and balances. */
    public List<AccountEntity> getCustomerAccounts(UserEntity employee, long customerId) {
        requireRole(employee, Role.EMPLOYEE);
        // The requested customer must exist and have the CUSTOMER role.
        UserEntity customer = users.findById(customerId)
                .orElseThrow(() -> new ValidationException("Customer not found."));
        if (customer.getRole() != Role.CUSTOMER) {
            throw new ValidationException("That user is not a customer.");
        }
        // Includes accounts where this customer is a joint owner.
        return accounts.findByUserId(customerId);
    }

    /** Lists applications still awaiting an employee's approval or denial. */
    public List<AccountEntity> getPendingApplications(UserEntity employee) {
        requireRole(employee, Role.EMPLOYEE);
        return accounts.findPending();
    }

    /** Applies an employee's decision to a pending account application. */
    @Transactional
    public AccountEntity reviewApplication(UserEntity employee, long accountId, boolean approve) {
        requireRole(employee, Role.EMPLOYEE);
        AccountEntity account = findAccount(accountId);
        // Already approved or denied applications cannot be reviewed again.
        if (account.getStatus() != AccountStatus.PENDING) {
            throw new ValidationException("Only pending applications can be reviewed.");
        }
        // The ternary chooses APPROVED for true and DENIED for false.
        // The DAO checks pending status again while holding the account's row lock.
        return accounts.updateStatus(accountId, approve ? AccountStatus.APPROVED : AccountStatus.DENIED);
    }

    /** Requires a supplied user with a positive database ID and the expected role. */
    private void requireRole(UserEntity user, Role expected) {
        // AuthService handles username/password login; this helper checks the supplied user's role.
        if (user == null || user.getId() <= 0 || user.getRole() != expected) {
            throw new ValidationException(expected == Role.CUSTOMER
                    ? "A customer login is required." : "An employee login is required.");
        }
    }

    /** Loads an account and checks both membership and approval before a money operation. */
    private AccountEntity ownedApprovedAccount(UserEntity customer, long accountId) {
        AccountEntity account = findAccount(accountId);
        // Check all owners, not just AccountEntity.userId, which identifies the original applicant.
        if (!accounts.isOwner(accountId, customer.getId())) {
            throw new ValidationException("You can only change your own accounts.");
        }
        requireApproved(account);
        return account;
    }

    /** Rejects invalid IDs and turns a missing Optional account into a validation error. */
    private AccountEntity findAccount(long accountId) {
        if (accountId <= 0) {
            throw new ValidationException("Account ID must be a positive number.");
        }
        // Return the entity when present; otherwise throw the supplied validation exception.
        return accounts.findById(accountId)
                .orElseThrow(() -> new ValidationException("Account not found."));
    }

    /** Prevents money operations until an employee has approved the account. */
    private void requireApproved(AccountEntity account) {
        if (account.getStatus() != AccountStatus.APPROVED) {
            throw new ValidationException("Transactions require an approved account.");
        }
    }

    /** Requires a positive, supported amount with no more than two decimal places. */
    private BigDecimal validateAmount(BigDecimal amount) {
        // signum() returns zero for zero, a negative value for negative amounts, and positive otherwise.
        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException("Amount must be greater than zero.");
        }
        // scale() is the number of decimal places in the BigDecimal representation.
        if (amount.scale() > 2) {
            throw new ValidationException("Amount must have at most two decimal places.");
        }
        if (amount.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("Amount exceeds the supported account balance.");
        }
        // Normalize values such as 10 to 10.00, keeping the same monetary units and value.
        return amount.setScale(2);
    }

    /** Rejects a requested withdrawal/transfer larger than the current account balance. */
    private void checkFunds(AccountEntity account, BigDecimal amount) {
        // compareTo() compares numeric values; a negative result means the balance is smaller.
        if (account.getBalance().compareTo(amount) < 0) {
            throw new ValidationException("Insufficient funds.");
        }
    }

    /** Rejects a proposed balance that would exceed the database column's supported maximum. */
    private void checkBalanceLimit(BigDecimal balance) {
        if (balance.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("The resulting balance would exceed the account limit.");
        }
    }
}
