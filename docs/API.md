# API Guide

This guide covers the shared setup, David's user API, and Alexander's bank account API. See the [team work plan](TEAM_WORK_PLAN.md) for ownership and presentation preparation.

- [Setup](#setup)
- [Users](#users)
- [Bank Accounts](#bank-accounts)
- [Verification](#verification)

## Setup

### Database and private configuration

The same RDS instance, database, username, and password can be reused from Project 0. Use a separate `project_1` schema to keep Project 0's tables and presentation data separate. A local `.env` has been copied from Project 0 with `currentSchema=project_1` added to its URL. `.env` is ignored by Git; `.env.example` documents the Project 1 schema and optional bootstrap flag.

In DBeaver or another PostgreSQL SQL client, connect to your existing database and:

1. Run [create-project-1-schema.sql](../src/main/resources/db/create-project-1-schema.sql). Your database login needs permission to create schemas.
2. Set the connection's active schema to `project_1`, or execute `SET search_path TO project_1;` in the same SQL session.
3. Run [schema.sql](../src/main/resources/db/schema.sql) in that schema. It creates the user, account, and ownership tables without removing existing data.
4. When upgrading existing tables, run [001_add_admin_role.sql](../src/main/resources/db/migrations/001_add_admin_role.sql) if ADMIN is not yet allowed, and [002_add_closed_accounts.sql](../src/main/resources/db/migrations/002_add_closed_accounts.sql) to allow CLOSED accounts. `CREATE TABLE IF NOT EXISTS` alone does not update existing constraints.
5. Install [account-procedures.sql](../src/main/resources/db/account-procedures.sql) in the same schema. Admin closure invokes this procedure; see [account closure and stored procedure](#account-closure-and-stored-procedure). The closure migration and procedure were installed in the Project 1 RDS schema on 2026-12-03; Spring Boot startup/JPA validation passed with bootstrap disabled.
6. For the master ADMIN in the new schema, set `BANK_BOOTSTRAP_ENABLED=true` in your private `.env` and supply `MASTER_EMPLOYEE_USERNAME` and `MASTER_EMPLOYEE_PASSWORD`. The variable names are retained for compatibility; the created role is ADMIN. After provisioning, turn the flag off. An existing ADMIN must have matching credentials; an existing EMPLOYEE or CUSTOMER with that username produces a conflict rather than being promoted. Bootstrap is off by default.

The URL format is `jdbc:postgresql://your-endpoint:5432/your_database?sslmode=require&currentSchema=project_1`. The schema must exist before startup. `src/main/resources/application.yml` references `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, preserving the Project 0 variable names. Keep shared settings and defaults in YAML and private values in `.env`. Quoted `.env` values are supported; process environment values override `.env`. No credentials belong in Git or the Postman collection.

Startup uses Hibernate `ddl-auto: validate` and disables automatic SQL initialization. It does not create or migrate tables. The Project 1 RDS schema contains all three tables, the ADMIN role constraint, the CLOSED status constraint, and the closure procedure. The migration and procedure were installed on 2026-12-03, and Spring Boot startup/JPA validation passed with bootstrap disabled.

### Build and run

Use JDK 17+ and Maven. Run from the project root so the application can find `.env`:

```powershell
mvn verify
java -jar target/project_1-1.0-SNAPSHOT.jar
```

Running `Main.main()` in IntelliJ starts the same Spring Boot server. The default base URL is **`http://localhost:8080`**, also reachable as `http://127.0.0.1:8080`. `SERVER_ADDRESS` and `SERVER_PORT` override the default `127.0.0.1:8080` binding. The base path `/` has no homepage and can return 404 (Not Found); send requests to the mapped endpoints.

The application follows controller ? service ? repository using Spring Boot 4.2.0, constructor injection, Spring Data JPA, request/response DTOs, and service transactions. Services inject `UserRepository` and `BankAccountRepository` directly. Authentication handles username normalization, password hashing, and duplicate usernames; `BankingService` owns account rules, row locks, refreshes, and atomic writes.

### Authentication

Protected endpoints use HTTP Basic authentication. Credentials are verified by the PBKDF2 login service on every request; there is no separate login endpoint or login session. Public customer registration requires no authentication. Use HTTPS when exposing the server beyond local development. Request-supplied IDs or role fields never determine the caller's privileges.

## Users

David's user-side work includes customer registration, admin-only employee registration, staff views of customer personal information, user DTOs, and ADMIN bootstrap support. `UserController` handles these routes and their error responses.

### Endpoints

| Method and path | Access | Response |
| --- | --- | --- |
| `POST /api/v1/customers` | Public | `201 (Created)`, new customer DTO |
| `POST /api/v1/employees` | Authenticated ADMIN only | `201 (Created)`, new employee DTO |
| `GET /api/v1/customers` | Authenticated EMPLOYEE or ADMIN | `200 (OK)`, customer DTO array ordered by ID |
| `GET /api/v1/customers/{customerId}` | Authenticated EMPLOYEE or ADMIN | `200 (OK)`, one customer DTO |

### Registration and response fields

Registration JSON:

```json
{
  "username": "alice",
  "password": "choose-a-private-password",
  "firstName": "Alice",
  "lastName": "Baker",
  "email": "alice@example.com"
}
```

Public customer registration always assigns CUSTOMER, even if a caller adds a `role` property. To create an employee, an ADMIN sends the same JSON fields to `POST /api/v1/employees` with HTTP Basic credentials. That endpoint always assigns EMPLOYEE; customers and employees receive 403 (Forbidden), and no request field can grant ADMIN. Usernames are trimmed and lowercased (3-50 letters, digits, underscores, dots, or hyphens). Passwords must contain 8-128 characters and cannot be blank. Names are trimmed and limited to 100 characters; email must be valid and at most 254 characters. Passwords are hashed before persistence.

Responses contain only `id`, `username`, `firstName`, `lastName`, `email`, and `role`. Passwords, password hashes, and entity/account relationships are excluded.

### Errors

| Status | Meaning |
| --- | --- |
| `400 (Bad Request)` | Invalid fields, JSON, or customer ID |
| `401 (Unauthorized)` | Missing/malformed authorization or incorrect credentials; includes Basic challenge |
| `403 (Forbidden)` | Authenticated caller lacks EMPLOYEE/ADMIN privileges |
| `404 (Not Found)` | Customer does not exist, or requested ID belongs to a staff user |
| `409 (Conflict)` | Username already registered, including a duplicate insert race |
| `500 (Internal Server Error)` | Database failure; SQL/connection details are excluded from the response |

Errors use JSON Problem Details (`status`, `title`, `detail`). Customer lookups never expose staff records as customers. Employee creation is exposed only through the authenticated admin-only endpoint; there is no HTTP endpoint for granting ADMIN. `AuthService.registerAdmin` requires an existing admin actor; the opt-in startup bootstrap creates the first ADMIN through `AuthService.ensureMasterAdmin`.

## Bank Accounts

Alexander's account endpoints were integrated from `alex-2` commit `1d83f71`, including employee approval and denial. `BankingController` returns flat `AccountResponse` DTOs and handles account errors locally. The integrated API also supports admin operations on all accounts and zero-balance account closure. User registration remains in `UserController`; the overlapping `AuthController` is not included.

All account routes require HTTP Basic credentials. Existing successful account responses use HTTP 200 (OK).

### Endpoints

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

### Permissions and errors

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
| `400 (Bad Request)` | Missing/malformed parameters, invalid account/customer IDs, or a banking service rule failure |
| `401 (Unauthorized)` | Missing/malformed Basic authentication or incorrect credentials; includes a Basic challenge |
| `403 (Forbidden)` | Authenticated customer or employee attempts admin-only closure |
| `500 (Internal Server Error)` | Database failure; SQL and connection details are excluded |

Errors use JSON Problem Details. The inherited banking service reports permission, ownership,
missing-record and operation failures through `ValidationException`, so those failures currently
return 400 (Bad Request). Closure's admin restriction returns 403 (Forbidden). UserController's existing 403 (Forbidden)/404 (Not Found) behavior is unchanged.

### Account closure and stored procedure

Run these scripts manually in the intended PostgreSQL Project 1 schema before using closure:

1. Set the active schema with `SET search_path TO project_1;`. For a fresh database, first run
   [schema.sql](../src/main/resources/db/schema.sql) there.
2. For existing account tables, run [002_add_closed_accounts.sql](../src/main/resources/db/migrations/002_add_closed_accounts.sql).
   It replaces the status constraint and renames any existing `CANCELLED` values to `CLOSED`
   without deleting any records. The existing zero-balance constraint also applies to closed accounts. It is safe to rerun.
3. Run [account-procedures.sql](../src/main/resources/db/account-procedures.sql) in the same schema.
   It creates or replaces `close_bank_account(BIGINT)` without changing account data.

The application invokes the procedure from `BankingService.closeAccount()` through
the Spring Data repository's native `CALL`. The service verifies ADMIN, locks and refreshes the
account, and rejects nonzero balances. The procedure locks/checks the balance again and changes
only the status. The service refreshes the managed entity afterward so the response reflects the
database update. The procedure has no COMMIT and participates in the existing Spring transaction,
consistent with [PostgreSQL CALL transaction rules](https://www.postgresql.org/docs/17/sql-call.html).

## Verification

### Automated tests

`mvn verify` with PostgreSQL tests enabled passed all 147 tests, including five actual PostgreSQL
tests, with 100% service line coverage. The five PostgreSQL tests are skipped by default.

`BankingApiIntegrationTest` uses real HTTP handlers, services, password checks, and JPA against
isolated H2 tables. It covers account routes, admin access, approvals and denials, joint-owner access,
unauthorized access, invalid inputs, persisted money movements, rollback, and absence of the
overlapping authentication routes. Existing user tests run in the same build.
`BankingControllerExceptionTest` checks local database-error handling without controller advice.

User HTTP/JPA tests also cover customer and employee registration, role restrictions, credential-safe responses, and repeatable ADMIN migration. Authentication and bootstrap tests cover invalid user state, duplicate-insert races, concurrent startup, password preservation, and rejection of conflicting non-admin accounts. `UserControllerExceptionTest` verifies that database failures are handled locally without exposing database details. Account persistence tests cover joint ownership, transfer rollback, concurrent withdrawals, opposite transfers, and stale account refreshes.

### PostgreSQL integration tests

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

### Postman collections and RDS results

For repeatable presentation practice, import [Project_1_Demo.postman_environment.json](postman/Project_1_Demo.postman_environment.json)
and select **Project 1 Demo**. Set its private local `adminPassword` from `.env`.
This environment enables `demoMode=true`, which uses the five fixed `demo.p1.*` usernames listed
in the [presentation script](PROJECT_1_PRESENTATION_SCRIPT.md#fixed-practice-values).
Before repeating a demo, execute the complete [reset-demo.sql](postman/reset-demo.sql) in DBeaver
against the Project 1 database. It deletes only those demo users and their accounts in `project_1`,
preserves the admin and unrelated records, and refuses unexpected identities or accounts shared
with non-demo users. IDs remain generated automatically. Reimport the updated collections to use
this mode; without it, they continue generating fresh usernames. The fixed demo collections passed
two local PostgreSQL runs of 59 requests and 132 assertions each, with the reset between runs.
Reset checks also verified repeat execution, unrelated-record preservation, and both refusal guards. The reset now uses one atomic block without temporary tables and clears an unfinished transaction first; use a dedicated reset editor after finishing other SQL work. Check DBeaver's Output panel for `Demo reset complete` and the removed counts. Recovery from an aborted session was verified with automatic and manual commit modes.

Import both collections and set `baseUrl` to the running application. Supply private `adminUsername` and `adminPassword` environment values. Keep real credentials out of Git and exported collections. Run each collection in order against the intended test schema.

| Section | Collection | Requests | Assertions |
| --- | --- | --- | --- |
| Users | [Project_1_Users.postman_collection.json](postman/Project_1_Users.postman_collection.json) | 17 | 28 |
| Bank Accounts | [Project_1_Accounts_Admin.postman_collection.json](postman/Project_1_Accounts_Admin.postman_collection.json) | 42 | 104 |
| **Total** | | **59** | **132** |

The user collection generates fresh customer and employee usernames and saves `customerId`. It covers registration, duplicate usernames, staff/admin reads, denied access, missing or incorrect credentials, missing customers, and validation. Its protected employee-registration request creates the employee used for subsequent staff reads.

The account collection creates fictional customers, an employee, personal/joint accounts, and a closed account. It covers approvals and denials, joint-owner access, admin transactions, invalid amounts, overdrafts, role/ownership restrictions, account closure, and retained history.

Both collections passed against the packaged application and isolated local PostgreSQL, and against the migrated Project 1 RDS schema on **2026-12-03**: **59 requests and 132 assertions, with no failures**, including `/close` and `CLOSED`. The runs retain fictional test records for inspection.

For a manual Postman check, register two customers through the user API, apply for a joint account
as one customer, approve it as an employee, and deposit/withdraw as either owner. Create and approve
another account, transfer funds to it, and confirm both balances through the account lists. Repeat
with missing credentials, an unrelated customer, a negative amount, an overdraft, and a pending or
denied or closed account.
