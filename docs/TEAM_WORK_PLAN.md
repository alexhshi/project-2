# Project 1: Two-person work plan

This plan follows the assignment in the root README. Both people own features through controller, service, repository, DTOs, and tests, so they can work in parallel and both practice the three layers.

## Existing starting point

- `AuthService`, `UserDao`, `JdbcUserDao`, `UserEntity`, and `PasswordHasher` provide customer registration, employee creation, and login.
- `BankingService`, `AccountDao`, and `JdbcAccountDao` provide individual/joint applications, employee approval/denial, balances, deposits, withdrawals, and transfers.
- `schema.sql` includes users, accounts, and account ownership. `procedures.sql` supports joint ownership.
- The inherited service tests and JaCoCo configuration provide a starting point for the required 80% service coverage. Rerun and adapt them as the implementation changes.
- REST endpoints, Spring Boot dependency injection, Spring Data JPA, DTO responses, an ADMIN role, and account cancellation still need implementation.

## Recommended ownership

| Owner | Features | Main code ownership | Required checks |
| --- | --- | --- | --- |
| You: users, access, and application setup | Spring Boot startup/build; registration and login; customer/employee/admin permissions; staff access to customer personal information; HTTP validation and error responses | `pom.xml`, application startup/config, authentication/security, user controller/service/repository, user entity/DTOs, `AuthServiceTest` | Registration/login success and failure; duplicate users; customers cannot grant themselves staff roles; unauthenticated and forbidden requests; no password hashes in responses |
| Teammate: accounts and banking | Personal/joint applications; owner account/balance views; employee approval/denial and account information; deposits, withdrawals, transfers; admin access to every account and account cancellation | Account/application/transaction controllers, banking services, account repository/entities/DTOs, SQL scripts, `BankingServiceTest` | Both joint owners can access the account; unrelated users cannot; negative/zero amounts and overdrafts fail; transfers are atomic; pending/denied/cancelled accounts reject transactions; admins can act across accounts |

Authentication and setup balance the larger banking feature set. Revisit the split after the first working endpoint. If accounts run behind, move a distinct feature such as employee application review into its own service/controller and assign it to you rather than editing `BankingService` simultaneously.

Both owners add Postman requests and assertions for their endpoints and write service tests as they implement each feature.

## Agree on these contracts together first

1. Choose the Java/Spring Boot versions, package layout, and database/schema for Project 1. Keep the RDS connection settings outside source control.
2. Sketch `bank_users`, `bank_accounts`, and `bank_account_owners`; agree on `CUSTOMER`, `EMPLOYEE`, `ADMIN`, and account states including cancellation. Decide what "edit all accounts" permits and whether cancellation requires a zero balance.
3. Agree on an authenticated actor/principal contract. Services must obtain the acting user's identity from authentication, not trust a user ID or role supplied in a request body. Admin operations use the same banking rules with explicit authorization for all accounts.
4. Agree on request/response DTOs, endpoint paths, and error handling. Return DTOs instead of JPA entities to avoid circular account/user serialization and leaking password hashes. Persist JPA entities in repositories and map them to DTOs at the service/API boundary.
5. Define how employee access maps to "their customers." The starter exposes all customers to employees; confirm whether the assignment expects customer assignment or bank-wide staff access.
6. Agree on repository/service interfaces before replacing JDBC. The account owner maintains the SQL scripts; the user owner coordinates user entity changes with them.

Possible endpoint groups to agree on (these are proposals, not implemented endpoints):

| Owner | Endpoint group | Purpose |
| --- | --- | --- |
| You | `/auth/register`, `/auth/login` | Customer registration and authentication |
| You | `/customers`, `/customers/{id}` | Authorized staff customer lookup |
| Teammate | `/accounts`, `/accounts/{id}` | Applications, owner access, account details |
| Teammate | `/accounts/{id}/deposits`, `/accounts/{id}/withdrawals`, `/transfers` | Money operations with ownership/admin authorization |
| Teammate | `/applications`, `/applications/{id}/decision` | Employee/admin approval and denial |
| Teammate | `/admin/accounts` | Admin account lookup, editing, and cancellation |

## Integration order

1. **Together:** agree on contracts, review the inherited schema/tests, and plan the API.
2. **You:** merge a small Spring Boot skeleton with dependencies, startup, and configuration conventions. Avoid rewriting the teammate's account code in this change.
3. **In parallel:** build the user and account features in separate branches using the agreed interfaces. Preserve `BigDecimal` money handling and validation while moving persistence to JPA. Transfers must update both accounts in one transaction; coordinate locking/concurrency handling for balance updates.
4. **Together:** connect authentication to account authorization and verify a complete register -> apply -> approve -> deposit -> transfer flow. Use a separate Project 1 database/schema so the new application does not alter Project 0 data.
5. **Both:** complete service tests and Postman success/failure scenarios. Run `mvn clean verify` and check the JaCoCo service report against the 80% target. Confirm both people can start the app from the README and SQL scripts.
6. **Together:** rehearse a 10-minute application-only presentation, leaving 5 minutes for questions. You demonstrate registration/login and role restrictions; your teammate demonstrates joint accounts, approvals, banking operations, and admin cancellation. Include one rejected request and show persistence.

## Git workflow

- Work in the `project_1` repository. `origin` points to Project 1 and `upstream` points to Project 0.
- Use short feature branches, for example `feature/auth-users`, `feature/account-jpa`, and `feature/admin-accounts`.
- Open small pull requests into `main`; the other person reviews each one. Merge shared setup first and pull the updated `main` regularly.
- Avoid simultaneous edits to `pom.xml`, shared security/configuration, the same entity, and the same SQL file. Name an owner before changing shared files.
- Once your teammate has repository access, they can clone `https://github.com/d4hy/project_1.git`. This new private repository has its own collaborator list.

## Definition of done

- All customer interactions use HTTP controllers with controller -> service -> repository separation.
- Spring JPA persists users, accounts, and joint ownership in PostgreSQL on AWS RDS; SQL scripts can set up a fresh database/schema.
- Customer, employee, and admin permissions match the README, including approvals, admin operations on all accounts, and cancellation.
- Service tests meet the 80% coverage target; Postman demonstrates both accepted and rejected operations.
- README, sample data, and the presentation match the implemented REST application. Revisit the stored-procedure stretch goal after the required features work; the inherited JDBC call alone does not demonstrate the new JPA application's integration.
