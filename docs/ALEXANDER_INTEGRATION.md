# Proposed integration contract for Alexander

Status: implemented on David's working branch, pending Alexander's review. No agreement or contact with Alexander is implied by this document. Account persistence has also been migrated to JPA; account HTTP endpoints/DTOs and admin operations remain his scope in [the work plan](TEAM_WORK_PLAN.md).

## Shared user persistence

- `org.example.entity.UserEntity` maps `bank_users` with generated `Long` ID, username, PBKDF2 password hash, first/last name, email, and string role. Existing `getId()` returns a primitive `long` for compatibility (0 means unsaved). JPA fields are mutable internally and have a protected no-argument constructor; business callers have getters only.
- The entity remains in the existing package. There is no user-to-account collection or cascading delete on the user. `AccountEntity` now maps a lazy owners collection through the existing `bank_account_owners(account_id, user_id)` join table; its scalar `userId` retains the original applicant from `bank_accounts.user_id`. A user lookup must not delete, replace, or modify account ownership.
- `UserRepository extends JpaRepository<UserEntity, Long>` supports normalized username lookup and customer-only queries ordered by ID. `JpaUserDao implements UserDao` adapts it to the existing account service interface; it is the only Spring-managed `UserDao` implementation. New code can inject this interface, or the Spring Data repository when appropriate. `JdbcUserDao` and the other inherited JDBC/console classes are archived under `scripts/legacy` and excluded from the application build.
- Account IDs, user IDs, and join-table IDs remain BIGINT. No account columns or account status values were changed in this user-side work.

## Account persistence ready for HTTP integration

`AccountRepository extends JpaRepository<AccountEntity, Long>` and `JpaAccountDao implements AccountDao` now use Spring Boot's YAML-configured datasource. `BankingService` is a Spring bean with service transaction boundaries. Ownership creation, approval/denial, deposits, withdrawals, and transfers persist through JPA. Money writes refresh and lock current account rows; transfers lock by ascending account ID and commit both balances together. No custom connection factory or database-config loader is needed by the application. See [account persistence](ACCOUNT_PERSISTENCE.md) for validation and remaining work.

## Roles and caller identity

- `Role` values are `CUSTOMER`, `EMPLOYEE`, `ADMIN`. `Role.isStaff()` is true for EMPLOYEE and ADMIN. The fresh SQL schema and `db/migrations/001_add_admin_role.sql` accept all three values. The migration is manual and must run in the intended schema for an existing database.
- Public registration always creates CUSTOMER. It never accepts role assignment. Staff/admin creation is not publicly exposed. Existing admin actors can call `AuthService.registerAdmin`; employees cannot grant ADMIN.
- `BasicAuthentication.authenticate(Authorization)` verifies stored credentials via `AuthService.login` and returns the persisted user with its stored role. Reuse it at account controller boundaries so user and account endpoints share caller resolution; do not trust actor IDs or roles supplied in request bodies/headers. Consider extracting it into a shared HTTP adapter if useful during integration.
- User customer-information endpoints allow EMPLOYEE and ADMIN, and reject CUSTOMER. Existing `BankingService` account authorization has not been expanded to implement admin account operations; Alexander needs to apply the README's admin rules there during migration. Customer-only account ownership and monetary rules must remain intact.
- Initial admin provisioning needs agreement: the current optional bootstrap provisions an employee only and never promotes an existing account. Database-owner provisioning of the first ADMIN must be explicit, after verifying the intended existing staff username/ID. There is no default admin credential.

## HTTP contract and ownership

David owns `UserController`, `UserService`, `AuthService`, `UserRepository`, `JpaUserDao`, user DTOs, Boot configuration, the user role migration, and their tests. Proposed user routes are `POST /api/v1/customers`, `GET /api/v1/customers`, and `GET /api/v1/customers/{customerId}`. The two GET routes require authenticated staff credentials.

`CreateUserRequest` has username, password, firstName, lastName, email. `UserResponse` has id, username, firstName, lastName, email, role. Account DTOs should reference user IDs or similarly flat user data and never serialize entities/password hashes. User routes do not include balances or account state; Alexander's account routes supply that information.

`ApiExceptionHandler` provides Problem Details for validation (400), unauthorized (401), forbidden (403), not found (404), duplicate username (409), and sanitized database errors (500). Account controllers can reuse the exception types; agree on error semantics before adding overlapping handlers. Other MVC errors retain Spring's native statuses.

Spring Boot starts from `org.example.Main`. Spring Data JPA manages both user and account persistence. The inherited console controller and JDBC classes remain as references under `scripts/legacy`, outside the application build. Alexander should add account REST endpoints/DTOs using the existing Spring-managed banking service and JPA beans. The current jar is an executable Boot jar; the old console rehearsal scripts need replacement with HTTP checks.

## Integration checks to perform together

1. Review this contract, endpoint paths, role inheritance, and initial ADMIN provisioning.
2. Review the migrated account/ownership mappings and keep their existing SQL columns; coordinate any schema changes with David.
3. Add account controllers/DTOs on top of the existing JPA entities, repositories, and service without introducing duplicate DAO beans or changing the user DTO contract.
4. Verify employee versus admin permissions, including admin approval/denial, all-account money operations, and cancellation; these are not completed by adding the ADMIN enum.
5. Run `mvn verify`, then the user/account Postman requests against the isolated Project 1 PostgreSQL schema. Preserve transfer atomicity and service coverage of at least 80%.
