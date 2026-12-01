# Project 1: Team work plan

Follow the Project 1 requirements in the [README](../README.md) and Week 2's `examples/week_2/springdemo` structure: **controller → service → repository**. Reuse the existing banking rules and validation from Project 0.

Checked items are implemented in the current code. Unchecked items still need implementation, integration, review, or manual verification.

## David

- [x] Set up Spring Boot following Week 2's `springdemo` structure.
- [x] Convert user persistence from JDBC to Spring Data JPA.
- [x] Add REST endpoints for customer registration and employee access to customer personal information.
- [x] Add user request/response DTOs that exclude passwords, password hashes, and entity relationships from responses.
- [x] Add user-side support for the ADMIN role, including opt-in master ADMIN bootstrap, staff access to customer personal information, and prevention of public staff/admin role assignment.
- [x] Update and add service tests for these features, plus HTTP/JPA integration tests.
- [ ] Review the shared ADMIN permissions with Alexander.

The implemented user routes are `POST /api/v1/customers`, `GET /api/v1/customers`, and `GET /api/v1/customers/{customerId}`. Both GET routes require authenticated EMPLOYEE or ADMIN credentials. See [user API setup](USER_API.md).

The shared account persistence foundation has also been implemented: `BankAccountEntity` and `BankAccountRepository` use Spring Data JPA for accounts and joint ownership. Services inject `UserRepository` and `BankAccountRepository` directly; there is no active DAO layer. `BankingService` owns Spring-managed transactions and account locking. The old JDBC connection configuration and console classes are historical references under [scripts/legacy](../scripts/legacy/README.md).

## Alexander

- [x] Convert account persistence and joint ownership from JDBC to Spring Data JPA. This foundation is already implemented in the shared code.
- [ ] Review and build on the existing account JPA mappings, Spring Data repositories, and banking service.
- [ ] Add REST endpoints for personal/joint account applications, balances, employee approval/denial, deposits, withdrawals, and transfers.
- [ ] Reuse the existing banking rules and validation when exposing those operations through HTTP, including role checks, ownership, approval status, positive amounts, balance limits, and overdraft prevention.
- [ ] Add admin functionality to view/edit all accounts, approve/deny applications, perform transactions on all accounts, and cancel accounts.
- [ ] Add account request/response DTOs. Return flat account data and owner IDs or usernames rather than serializing JPA entities.
- [ ] Update and add service tests for the new admin/cancellation behavior, plus HTTP integration tests for the account endpoints and permissions.

JPA persistence tests already cover personal/joint ownership, application decisions, money operations, transfer rollback, concurrent withdrawals, opposite transfers, and refreshing stale account state. Account HTTP endpoints and admin account operations are still pending. Existing customer/employee banking checks do not automatically give ADMIN access to all accounts.

For account routes, reuse `BasicAuthentication.authenticate()` to identify the caller and `ApiExceptionHandler` for errors. Keep the existing ownership mapping: `userId` identifies the original applicant, while the owners collection uses `bank_account_owners` without cascading changes to users. Preserve the existing refresh/row-lock checks and ascending account-ID lock order for atomic transfers.

## Together

- [ ] Review user/account relationships, endpoint paths, shared authentication, DTO fields, error responses, and ownership of shared files with Alexander.
- [x] Provide SQL table-creation scripts and configure PostgreSQL AWS RDS through the YAML datasource and private `.env` values.
- [x] Initialize the separate `project_1` schema and verify Spring Boot startup/JPA schema validation against RDS.
- [ ] Coordinate any further SQL changes needed for admin account cancellation and verify fresh database setup against the final mappings.
- [ ] Provision employee/admin test logins for the final API checks. Opt-in bootstrap creates the master ADMIN; public customer registration must continue to assign CUSTOMER only.
- [ ] Test the API through Postman. The [user collection](postman/Project_1_Users.postman_collection.json) is prepared; run it and add account/admin requests as those endpoints become available.
- [x] Meet the 80% service-layer coverage target in the current implementation. The latest `mvn verify` passed 113 tests with 100% service-line coverage.
- [ ] Maintain at least 80% service-layer coverage after the remaining features are integrated, and verify real PostgreSQL banking transactions through the API.
- [ ] Prepare and rehearse the 10-minute demonstration and 5-minute Q&A. Demonstrate the running application through HTTP/Postman requests; update the historical console presentation materials.

## Next steps

1. Review and share the existing Spring Boot/JPA foundation, including shared authentication, permissions, and the opt-in master ADMIN bootstrap.
2. Alexander adds account controllers and DTOs on top of the existing banking service and repositories, then implements admin account permissions and cancellation.
3. Coordinate any account-state/schema changes and add tests for the new behavior. Preserve atomic transfers, account locking, and joint ownership.
4. Run `mvn clean verify`, then run the complete user/account/admin Postman flow against the Project 1 RDS schema. Check unauthorized access, invalid amounts, overdrafts, and cancelled-account behavior.
5. Divide the demonstration between both teammates and rehearse within the 10-minute limit, followed by 5 minutes for questions.

## Week 2 structure

| Layer | Responsibility |
| --- | --- |
| Controller | Receive HTTP requests, validate request DTOs, resolve the authenticated caller, and return response DTOs with appropriate status codes. |
| Service | Enforce banking rules, permissions, ownership, and transaction boundaries. |
| Repository | Persist/query JPA entities through interfaces extending `JpaRepository`; services inject these interfaces directly. |
| Configuration | Use `application.yml` for datasource/shared settings and `.env` for private values. Spring Boot manages connections. |

TDD and sample data are encouraged. Invoking a stored procedure is a stretch goal; current JPA joint applications use the ownership mapping directly and do not invoke the archived JDBC procedure.
