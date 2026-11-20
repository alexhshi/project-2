package org.example.entity;

import java.math.BigDecimal;

/** A bank_accounts record containing its original applicant, balance, and status. */
public final class AccountEntity {
    private final long id;
    private final long userId;
    private final BigDecimal balance;
    private final AccountStatus status;

    public AccountEntity(long id, long userId, BigDecimal balance, AccountStatus status) {
        this.id = id;
        this.userId = userId;
        this.balance = balance;
        this.status = status;
    }

    public long getId() { return id; }

    /** Original applicant; all current account owners are stored in bank_account_owners. */
    public long getUserId() { return userId; }
    public BigDecimal getBalance() { return balance; }
    public AccountStatus getStatus() { return status; }
}
