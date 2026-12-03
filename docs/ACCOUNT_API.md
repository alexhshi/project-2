# Account API

`BankingController` integrates Alexander's account endpoints from `alex-2` commit `1d83f71`.
The methods, URLs, query parameters, and successful HTTP 200 responses are preserved.
Account responses now use `AccountResponse`, and errors are handled locally in this controller.
User registration remains in `UserController`; `AuthController` is not included.

Use `http://localhost:8080` as the default base URL and configure HTTP Basic authentication in
Postman for every request. Credentials are verified on each request; there is no login session
or separate login endpoint. Database and application setup are documented in [USER_API.md](USER_API.md).

## Routes

| Method and path | Caller | Required query parameters | Response |
| --- | --- | --- | --- |
| `POST /api/v1/accounts` | CUSTOMER | None | New pending account DTO |
| `POST /api/v1/accounts/jointapply` | CUSTOMER | `jointOwnerUsername` | New pending joint account DTO |
| `GET /api/v1/accounts` | CUSTOMER or ADMIN | None | Customer's owned accounts, or all accounts for ADMIN, ordered by ID |
| `GET /api/v1/accounts/{accountId}` | Owning CUSTOMER, EMPLOYEE or ADMIN | None | Owner username array, such as `["alice", "bob"]` |
| `GET /api/v1/accounts/{accountId}/details` | Owning CUSTOMER, EMPLOYEE or ADMIN | None | One account DTO |
| `PATCH /api/v1/accounts/{accountId}/deposit` | Owning CUSTOMER or ADMIN | `amount` | Updated account DTO |
| `PATCH /api/v1/accounts/{accountId}/withdraw` | Owning CUSTOMER or ADMIN | `amount` | Updated account DTO |
| `PATCH /api/v1/accounts/{accountId}/transfer` | Source-owning CUSTOMER or ADMIN | `toAccountId`, `amount` | Empty response body |
| `PATCH /api/v1/accounts/{accountId}/close` | ADMIN only | None | Closed account DTO; requires zero balance |
| `GET /api/v1/customers/{customerId}/accounts` | EMPLOYEE or ADMIN | None | Customer's account DTO array |
| `GET /api/v1/applications` | EMPLOYEE or ADMIN | None | Pending account DTO array |
| `PUT /api/v1/applications/{accountId}` | EMPLOYEE or ADMIN | `approve` (`true` or `false`) | Reviewed account DTO |

These routes take query parameters rather than JSON request bodies. For example, deposit with
`PATCH /api/v1/accounts/12/deposit?amount=25.00`, or approve with
`PUT /api/v1/applications/12?approve=true`.

An account DTO contains exactly these fields:

```json
{
  "id": 12,
  "userId": 3,
  "balance": 25.00,
  "status": "APPROVED"
}
```

`userId` identifies the original applicant. It is not the complete set of joint holders;
use the owner username route for that. Responses do not serialize JPA relationships or user records.
The account list routes include balances; the single-account GET preserves Alex's owner lookup behavior.

## Permissions and errors

The existing service rules remain in effect: only approved accounts support transactions,
either joint owner can transact, customer transfers require ownership of the source, amounts must be
positive with at most two decimal places, and overdrafts and balance overflow are rejected.
Write operations retain their existing transaction boundaries, refreshes and row locks.

Admins can read and transact on any account without owning it, and can approve/deny pending
applications. They still obey approval status, amount, overdraft and maximum-balance checks.
Only customers can apply for personal or joint accounts. Employees retain their existing read
and application-review permissions; they cannot perform money operations or close accounts.
Employee registration remains exclusively `POST /api/v1/employees`, requiring ADMIN credentials.

Closure is a retained `CLOSED` status, not row deletion. Any existing account with zero
balance can be closed, including pending and denied applications. Withdraw or transfer the
remaining balance first; closure never discards funds. Repeating closure returns the
same closed record. Ownership and historical reads remain available, but deposits, withdrawals,
transfers in either direction, and attempts to approve/reopen the account are rejected for all roles.

| Status | Meaning |
| --- | --- |
| `400` | Missing/malformed parameters, invalid account/customer IDs, or a banking service rule failure |
| `401` | Missing/malformed Basic authentication or incorrect credentials; includes a Basic challenge |
| `403` | Authenticated customer or employee attempts admin-only closure |
| `500` | Database failure; SQL and connection details are excluded |

Errors use JSON Problem Details. The inherited banking service reports permission, ownership,
missing-record and operation failures through `ValidationException`, so those failures currently
return 400. Closure's admin restriction returns 403. UserController's existing 403/404 behavior is unchanged.

## Database migration and stored-procedure stretch goal

Run these scripts manually in the intended PostgreSQL Project 1 schema before using closure:

1. Set the active schema with `SET search_path TO project_1;`. For a fresh database, first run
   [schema.sql](../src/main/resources/db/schema.sql) there.
2. For existing account tables, run [002_add_closed_accounts.sql](../src/main/resources/db/migrations/002_add_closed_accounts.sql).
   It replaces the status constraint and renames any existing `CANCELLED` values to `CLOSED`
   without deleting any records. The existing zero-balance
   constraint also applies to closed accounts. It is safe to rerun.
3. Run [account-procedures.sql](../src/main/resources/db/account-procedures.sql) in the same schema.
   It creates or replaces `close_bank_account(BIGINT)` without changing account data.

The application invokes the procedure from `BankingService.closeAccount()` through
the Spring Data repository's native `CALL`. The service verifies ADMIN, locks and refreshes the
account, and rejects nonzero balances. The procedure locks/checks the balance again and changes
only the status. The service refreshes the managed entity afterward so the response reflects the
database update. The procedure has no COMMIT and participates in the existing Spring transaction,
consistent with [PostgreSQL CALL transaction rules](https://www.postgresql.org/docs/17/sql-call.html).

These scripts were verified in an isolated local PostgreSQL 17.6 database and applied atomically
to the Project 1 RDS schema on 2026-12-03. A new connection confirmed the `CLOSED` constraint
and `close_bank_account` procedure; a procedure invocation correctly rejected a missing account.
Account data and ownership were preserved. Spring Boot startup/JPA validation passed with
bootstrap disabled. Both Postman collections subsequently passed against RDS: 59 requests and
132 assertions, including account closure. Startup continues
to validate rather than migrate.

## Verification

`mvn verify` with PostgreSQL tests enabled passed all 147 tests, including five actual PostgreSQL
tests, with 100% service line coverage. The five PostgreSQL tests are skipped by default.

`BankingApiIntegrationTest` uses real HTTP handlers, services, password checks, and JPA against
isolated H2 tables. It covers account routes, admin access, approvals and denials, joint-owner access,
unauthorized access, invalid inputs, persisted money movements, rollback, and absence of the
overlapping authentication routes. Existing user tests run in the same build.
`BankingControllerExceptionTest` checks local database-error handling without controller advice.

To run `PostgresAccountIntegrationTest`, select a dedicated disposable PostgreSQL database:

```powershell
$env:BANK_TEST_POSTGRES_URL = 'jdbc:postgresql://127.0.0.1:5432/bank_admin_test'
$env:BANK_TEST_POSTGRES_USERNAME = 'postgres'
$env:BANK_TEST_POSTGRES_PASSWORD = 'your-local-test-password'
mvn verify
```

This test clears users, accounts and ownership links in its selected database. Use an isolated test
database; ordinary tests override datasource settings and do not read the RDS connection from `.env`.
The PostgreSQL tests verify the real procedure, retained joint ownership, closed-account
restrictions, procedure rollback with its caller, direct SQL balance protection, repeatable migration,
and serialization of a racing deposit behind the closure lock.

Import [Project_1_Accounts_Admin.postman_collection.json](postman/Project_1_Accounts_Admin.postman_collection.json),
set private `adminUsername`/`adminPassword` environment values, and run it in order against a test
schema. It creates fictional customers, an employee and accounts for inspection. The user and
account/admin collections both passed against the packaged application and isolated PostgreSQL:
59 requests and 132 assertions total, with no failures (42/104 account/admin, 17/28 user).

For a manual Postman check, register two customers through the user API, apply for a joint account
as one customer, approve it as an employee, and deposit/withdraw as either owner. Create and approve
another account, transfer funds to it, and confirm both balances through the account lists. Repeat
with missing credentials, an unrelated customer, a negative amount, an overdraft, and a pending or
denied or closed account. On 2026-12-03, both collections also passed against the migrated
Project 1 RDS schema: 59 requests and 132 assertions, with no failures, including `/close` and
`CLOSED`. These runs create fictional test users and accounts and retain them for inspection.
