# Project 1: Team work plan

Follow the Project 1 requirements in the [README](../README.md) and Week 2's `examples/week_2/springdemo` structure: **controller â†’ service â†’ repository**. Reuse the existing banking rules and validation from Project 0.

Checked items are implemented in the current code. Unchecked items still need implementation, integration, review, or manual verification.

## David

- [x] Set up Spring Boot following Week 2's `springdemo` structure.
- [x] Convert user persistence from JDBC to Spring Data JPA.
- [x] Add REST endpoints for customer registration and employee access to customer personal information.
- [x] Add an admin-only employee registration endpoint (`POST /api/v1/employees`), with fixed EMPLOYEE assignment and credential-safe responses.
- [x] Add user request/response DTOs that exclude passwords, password hashes, and entity relationships from responses.
- [x] Add user-side support for the ADMIN role, including opt-in master ADMIN bootstrap, staff access to customer personal information, and prevention of public staff/admin role assignment.
- [x] Update and add service tests for these features, plus HTTP/JPA integration tests.
- [ ] Review the shared ADMIN permissions with Alexander.

The implemented user routes are `POST /api/v1/customers`, `GET /api/v1/customers`, `GET /api/v1/customers/{customerId}`, and `POST /api/v1/employees` (ADMIN only). Both GET routes require authenticated EMPLOYEE or ADMIN credentials. See [user API setup](API.md#users).

The shared account persistence foundation has also been implemented: `BankAccountEntity` and `BankAccountRepository` use Spring Data JPA for accounts and joint ownership. Services inject `UserRepository` and `BankAccountRepository` directly; there is no DAO layer. `BankingService` owns Spring-managed transactions and account locking.

## Alexander

- [x] Convert account persistence and joint ownership from JDBC to Spring Data JPA. This foundation is already implemented in the shared code.
- [ ] Review and build on the existing account JPA mappings, Spring Data repositories, and banking service.
- [x] Add REST endpoints for personal/joint account applications, balances, employee approval/denial, deposits, withdrawals, and transfers. Integrated from `alex-2` commit `1d83f71`.
- [x] Reuse the existing banking rules and validation when exposing those operations through HTTP, including role checks, ownership, approval status, positive amounts, balance limits, and overdraft prevention.
- [x] Add admin functionality to view/edit all accounts, approve/deny applications, perform transactions on all accounts, and close zero-balance accounts while preserving history.
- [x] Add flat account response DTOs rather than serializing JPA entities. Alex's query-parameter inputs are preserved; request bodies are not required. Owner usernames remain available through the existing lookup route.
- [x] Update and add service tests for admin/closure behavior, plus HTTP integration tests and actual PostgreSQL procedure, migration, rollback and locking tests.

JPA persistence tests already cover personal/joint ownership, application decisions, money operations, transfer rollback, concurrent withdrawals, opposite transfers, and refreshing stale account state. Account HTTP endpoints are integrated with local exception handlers and HTTP/JPA tests. See [bank account API](API.md#bank-accounts) for the routes and response contract. The overlapping `AuthController` was excluded: employee registration stays in `UserController`, admin creation uses the existing opt-in bootstrap, and Basic authentication verifies credentials on each request. Admin access to all accounts and zero-balance closure are now implemented and tested. The closure migration and procedure were installed in the Project 1 RDS schema on 2026-12-03; Spring Boot startup/JPA validation also passed.

For account routes, reuse `BasicAuthentication.authenticate()` to identify the caller and add local `@ExceptionHandler` methods in the account controller, following `UserController`. Keep the existing ownership mapping: `userId` identifies the original applicant, while the owners collection uses `bank_account_owners` without cascading changes to users. Preserve the existing refresh/row-lock checks and ascending account-ID lock order for atomic transfers.

## Together

- [ ] Review user/account relationships, endpoint paths, shared authentication, DTO fields, error responses, and ownership of shared files with Alexander.
- [x] Provide SQL table-creation scripts and configure PostgreSQL AWS RDS through the YAML datasource and private `.env` values.
- [x] Initialize the separate `project_1` schema and verify Spring Boot startup/JPA schema validation against RDS.
- [x] Apply the closure migration and stored procedure to RDS. On 2026-12-03, installed `002_add_closed_accounts.sql` and `close_bank_account` atomically in `project_1`, confirmed the committed constraint/procedure through a new connection, verified a procedure invocation, and passed Spring Boot startup/JPA validation with bootstrap disabled. Account data and ownership were preserved.
- [x] Provision employee/admin test logins. The configured master ADMIN was created through opt-in bootstrap and a test EMPLOYEE through the protected HTTP endpoint on 2026-12-03. Public registration still assigns CUSTOMER only.
- [x] Repeat combined Postman checks against migrated RDS. On 2026-12-03, both collections passed against the packaged application and Project 1 RDS schema: 59 requests and 132 assertions (42/104 account/admin, 17/28 user), including `/close`, `CLOSED`, permissions, and retained history. The same combined flow also passed against isolated local PostgreSQL.
- [x] Meet the 80% service-layer coverage target. With PostgreSQL tests enabled, `mvn verify` passed all 147 tests with 100% service line coverage.
- [x] Maintain at least 80% service coverage after admin/closure integration, and verify real PostgreSQL banking transactions through the API locally.
- [ ] Prepare and rehearse the 10-minute demonstration and 5-minute Q&A. Demonstrate the running application through HTTP/Postman requests.

## Next steps

1. Review and share the existing Spring Boot/JPA foundation, including shared authentication, permissions, and the opt-in master ADMIN bootstrap.
2. Review the completed account/admin controller, DTOs, closure rules and PostgreSQL tests with Alexander.
3. Divide the demonstration between both teammates and rehearse within the 10-minute limit, followed by 5 minutes for questions. RDS migration, startup validation, and both Postman collections are complete.

## Week 2 structure

| Layer | Responsibility |
| --- | --- |
| Controller | Receive HTTP requests, validate request DTOs, resolve the authenticated caller, and return response DTOs with appropriate status codes. |
| Service | Enforce banking rules, permissions, ownership, and transaction boundaries. |
| Repository | Persist/query JPA entities through interfaces extending `JpaRepository`; services inject these interfaces directly. |
| Configuration | Use `application.yml` for datasource/shared settings and `.env` for private values. Spring Boot manages connections. |

The stored-procedure stretch goal is implemented: admin closure invokes PostgreSQL `close_bank_account` through the Spring Data repository in the service transaction. The procedure is defined in `db/account-procedures.sql` and verified against actual local PostgreSQL. Joint applications continue to use JPA ownership mappings directly.
