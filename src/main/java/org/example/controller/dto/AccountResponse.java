package org.example.controller.dto;

import org.example.entity.AccountStatus;
import org.example.entity.BankAccountEntity;

import java.math.BigDecimal;

/** Flat account snapshot. userId is the original applicant; joint holders use the owner lookup route. */
public record AccountResponse(long id, long userId, BigDecimal balance, AccountStatus status) {
    public static AccountResponse from(BankAccountEntity account) {
        return new AccountResponse(account.getId(), account.getUserId(), account.getBalance(), account.getStatus());
    }
}
