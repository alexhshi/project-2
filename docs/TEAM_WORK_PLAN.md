# Project 1: Two-person work plan

Scope comes from the Project 1 assignment in the root README. Use the training repository's `examples/week_2/springdemo` as the reference for the Spring Boot structure. Reuse Project 0's banking rules and tests wherever they still apply.

David's user-side implementation is available for local review: see [user API setup](USER_API.md) and [the proposed integration contract for Alexander](ALEXANDER_INTEGRATION.md). Account persistence and joint ownership have also been migrated to JPA; see [account persistence](ACCOUNT_PERSISTENCE.md). Alexander's remaining work includes account HTTP endpoints/DTOs and admin account operations. The contract is a proposal awaiting his review, not an agreed decision.

## Follow the Week 2 example

| Week 2 example | Banking application equivalent |
| --- | --- |
| `SpringdemoApplication` | Spring Boot entry point replacing console startup |
| `StudentController` | REST controllers receiving HTTP requests and returning `ResponseEntity` responses |
| `StudentService` | `@Service` classes using constructor injection and `@Transactional` for database changes |
| `StudentRepository` | User/account repositories extending `JpaRepository` |
| `repository/entity` | JPA entities for users, accounts, and joint ownership |
| `CreateStudentRequest`, `StudentResponse` | Request/response DTOs; responses avoid circular user/account relationships |
| `application.yml` | PostgreSQL AWS RDS connection configuration |

The assignment does not specify HTTP Basic authentication, JWT, OAuth, or Spring Security, and the Week 2 demo does not implement them. They are not deliverables in this plan. Preserve the existing banking role and ownership checks and extend them for the required admin operations. Customer registration with a username/password is required; a new login endpoint or authentication framework is not explicitly listed in the assignment.

The user-side implementation uses a small HTTP Basic adapter around the existing login service to verify the caller of staff-only routes. It does not add Spring Security or a token/login endpoint. This keeps personal-information access tied to a verified employee/admin rather than a caller-supplied identity.

## Already implemented in Project 0

These features need adaptation to REST/JPA, rather than being built again from scratch:

- Customer registration, password hashing, and existing login logic in `AuthService`.
- Personal and joint account applications and account ownership checks.
- Deposits, withdrawals, transfers, positive-amount validation, balance limits, and overdraft prevention.
- Employee customer/account views and account application approval/denial.
- PostgreSQL tables, sample data, and a joint-account stored procedure invoked through JDBC.
- Service-layer JUnit tests and JaCoCo coverage configuration.

JPA transaction handling now replaces the JDBC repository transaction code. Account HTTP endpoints and the new admin behavior remain necessary to complete the assignment.

## Split the remaining work

| Owner | Migration work | New required work |
| --- | --- | --- |
| You | Set up Spring Boot following the demo; configure RDS; convert user persistence to JPA; expose customer registration and employee customer-information views through controllers and DTOs | User-side support for the ADMIN role, coordinated with the teammate's account operations |
| Teammate | Build on the migrated JPA account persistence and joint ownership; expose applications, account/balance views, employee approval/denial, deposits, withdrawals, and transfers through controllers and DTOs | Admin viewing/editing of all accounts, approval/denial and money operations across all accounts, and account cancellation |
| Both | Adapt existing service tests for your respective changes, add Postman requests for your endpoints, and update the SQL scripts together | Tests for the new admin/cancellation behavior and the final presentation |

Each person implements the controller, service, repository, entities, DTOs, and tests needed for their own features. Coordinate changes to shared entities and SQL before editing them.

The teammate's existing banking features are mostly migration work. Admin behavior and cancellation are the main new banking features. Your existing registration and employee lookup behavior is also migration work. Reassess the workload after the Spring Boot setup and first JPA-backed endpoint are working.

## Work order

1. **Together:** agree on user/account JPA relationships, request/response DTO fields, and endpoint paths. Identify shared files so only one person edits each at a time.
2. **You:** add the Spring Boot entry point, Maven configuration, and database configuration using the demo's structure. Merge this setup so both people can build on it.
3. **Separately:** implement your assigned features. Reuse existing service validation. Preserve joint ownership and ensure a transfer updates both balances in one transaction.
4. **Together:** integrate the user and account changes, including the ADMIN role and cancellation state. Verify customer, employee, and admin behavior against the README.
5. **Both:** run service tests and check the assignment's 80% service coverage target. Use Postman to test registration, personal/joint applications, employee views and decisions, banking operations, admin actions, and invalid amounts/overdrafts. Confirm the SQL scripts and RDS configuration support a fresh setup.
6. **Together:** prepare a 10-minute demonstration of the running application through HTTP requests, followed by 5 minutes for questions. Divide the demonstration around the features each person worked on.

Use short feature branches and have the other person review each pull request. The teammate needs collaborator access to the private `project_1` repository before cloning it.

## Required versus optional

- **Required:** Spring Boot; Controller -> Service -> Repository; REST HTTP requests; customer registration; personal/joint accounts; valid deposits/withdrawals/transfers; employee customer information and account decisions; all listed admin features; service-layer JUnit coverage; Postman testing; SQL table creation; PostgreSQL AWS RDS through Spring JPA; entities and DTOs; the presentation.
- **Encouraged:** TDD and sample data. Reuse the inherited sample data where it fits the updated schema.
- **Stretch goal:** a stored procedure invoked from the new application. Project 0 already has one, but retaining it in the JPA implementation is optional after the required features work.
