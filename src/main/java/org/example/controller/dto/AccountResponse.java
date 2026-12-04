package org.example.controller.dto;

import org.example.entity.AccountStatus;
import org.example.entity.BankAccountEntity;

import java.math.BigDecimal;

/**
 * Used by BankingController.applyForAccount(), applyForJointAccount(), getAccount(), closeAccount(),
 * deposit(), withdraw(), and reviewApplication() to return an account after a BankingService call.
 * The controller calls AccountResponse.from(...) to copy the returned BankAccountEntity's fields.
 * BankingController.getMyAccs(), getCustAccs(), and getPendingApplications() also use from(...)
 * to turn each account in a service result into an AccountResponse for the response list.
 *
 * Excludes user records, credentials, and JPA relationships. Owner usernames are returned separately
 * by BankingController.getAccountOwnerUsernames() through GET /api/v1/accounts/{accountId}.
 * BankingService handles permissions and banking rules before the controller creates this response.
 * Transfers return an empty body instead of AccountResponse.
 *
 * @param id the database-generated primary key from bank_accounts.id, copied from the account
 *           entity. This identifies the bank account and is used as accountId in API URLs.
 *           Java's long is a 64-bit integer, matching the database's BIGINT ID type.
 * @param userId the original applicant's bank_users.id, stored in bank_accounts.user_id.
 *               This identifies a user, while id identifies the account. Joint owners are
 *               recorded separately in bank_account_owners.
 * @param balance the account's current balance, copied from bank_accounts.balance
 * @param status the account's current PENDING, APPROVED, DENIED, or CLOSED status
 */
public record AccountResponse(long id, long userId, BigDecimal balance, AccountStatus status) {
    public static AccountResponse from(BankAccountEntity account) {
        return new AccountResponse(account.getId(), account.getUserId(), account.getBalance(), account.getStatus());
    }
}
