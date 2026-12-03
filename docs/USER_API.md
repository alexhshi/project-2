# User API setup and review

This implements David's user-side scope on the `David` branch: Spring Boot setup, JPA user persistence, customer registration, staff views of personal information, user DTOs, ADMIN user support, and service tests. Account persistence and joint ownership also use JPA. Alexander's account endpoints are now integrated with response DTOs and local error handlers; see the [account API](ACCOUNT_API.md). Admin account management and stored-procedure closure are implemented; see the [team work plan](TEAM_WORK_PLAN.md) for review and RDS deployment steps.

Services depend directly on `UserRepository` and `BankAccountRepository`; custom DAO interfaces and adapters have been removed. Authentication owns normalization and duplicate-username translation. BankingService owns account rules, row locking/refresh, and atomic write transactions.

## Database and private configuration

The same RDS instance, database, username, and password can be reused from Project 0. Use a separate `project_1` schema to keep Project 0's tables and presentation data separate. A local `.env` has been copied from Project 0 with `currentSchema=project_1` added to its URL. `.env` is ignored by Git; `.env.example` documents the Project 1 schema and optional bootstrap flag.

In DBeaver or another PostgreSQL SQL client, connect to your existing database and:

1. Run [create-project-1-schema.sql](../src/main/resources/db/create-project-1-schema.sql). Your database login needs permission to create schemas.
2. Set the connection's active schema to `project_1`, or execute `SET search_path TO project_1;` in the same SQL session.
3. Run [schema.sql](../src/main/resources/db/schema.sql) in that schema. It creates the user, account, and ownership tables without removing existing data.
4. When upgrading existing tables, run [001_add_admin_role.sql](../src/main/resources/db/migrations/001_add_admin_role.sql) if ADMIN is not yet allowed, and [002_add_closed_accounts.sql](../src/main/resources/db/migrations/002_add_closed_accounts.sql) to allow CLOSED accounts. `CREATE TABLE IF NOT EXISTS` alone does not update existing constraints.
5. Install [account-procedures.sql](../src/main/resources/db/account-procedures.sql) in the same schema. Admin closure invokes this procedure; see [account API setup](ACCOUNT_API.md#database-migration-and-stored-procedure-stretch-goal). The closure migration and procedure were installed in the Project 1 RDS schema on 2026-12-03; Spring Boot startup/JPA validation passed with bootstrap disabled.
6. For the master ADMIN in the new schema, set `BANK_BOOTSTRAP_ENABLED=true` in your private `.env` and supply `MASTER_EMPLOYEE_USERNAME` and `MASTER_EMPLOYEE_PASSWORD`. The variable names are retained for compatibility; the created role is ADMIN. After provisioning, turn the flag off. An existing ADMIN must have matching credentials; an existing EMPLOYEE or CUSTOMER with that username produces a conflict rather than being promoted. Bootstrap is off by default.

The URL format is `jdbc:postgresql://your-endpoint:5432/your_database?sslmode=require&currentSchema=project_1`. The schema must exist before startup. `src/main/resources/application.yml` references `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, preserving the Project 0 variable names. Keep shared settings and defaults in YAML and private values in `.env`. Quoted `.env` values are supported; process environment values override `.env`. No credentials belong in Git or the Postman collection.

Startup uses Hibernate `ddl-auto: validate`, disables automatic SQL initialization, and does not create or migrate tables. The configured RDS database now has the separate `project_1` schema, all three tables, and the ADMIN-capable user role constraint. A Spring Boot startup check against RDS passed with employee bootstrap disabled. On 2026-12-03, the user Postman collection passed against the running backend and RDS: 17 requests and 28 assertions, with no failures. The combined user/account collections subsequently passed against migrated RDS: 59 requests and 132 assertions, including account closure.

## Build and run

Use JDK 17+ (matching the demo's Java target) and Maven:

```powershell
mvn verify
java -jar target/project_1-1.0-SNAPSHOT.jar
```

This follows Week 2's `springdemo`: Spring Boot 4.2.0, `@RestController`, constructor injection, `@Service`, `@Transactional`, `JpaRepository`, validation, request/response DTOs, and `application.yml`. The existing `org.example.entity.UserEntity` package is retained to avoid breaking the account-side contracts. Unlike the demo's indentation, `spring.jpa` is alongside `spring.datasource` so Hibernate settings take effect.

The REST server listens on `127.0.0.1:8080`. `SERVER_ADDRESS` and `SERVER_PORT` can override it. Employee/admin reads use HTTP Basic credentials verified through the existing PBKDF2 login service on each request. This is a small adapter preserving the inherited access checks, without adding Spring Security or a token/login system. Use HTTPS if exposing the server beyond local development. Request-supplied IDs or role fields never determine the caller's privileges.

## Endpoints

The backend base URL is **`http://localhost:8080`**, also reachable as `http://127.0.0.1:8080` with the default configuration. Add the path below to that base URL: for example, customer registration is **POST `http://localhost:8080/api/v1/customers`**. Run `Main.main()` or the packaged JAR first and wait for successful startup. The base URL `/` has no homepage and can return 404; use a mapped endpoint in Postman.

| Method and path | Access | Response |
| --- | --- | --- |
| `POST /api/v1/customers` | Public | `201`, new customer DTO |
| `POST /api/v1/employees` | Authenticated ADMIN only | `201`, new employee DTO |
| `GET /api/v1/customers` | Authenticated EMPLOYEE or ADMIN | `200`, customer DTO array ordered by ID |
| `GET /api/v1/customers/{customerId}` | Authenticated EMPLOYEE or ADMIN | `200`, one customer DTO |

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

Public customer registration always assigns CUSTOMER, even if a caller adds a `role` property. To create an employee, an ADMIN sends the same JSON fields to `POST /api/v1/employees` with HTTP Basic credentials. That endpoint always assigns EMPLOYEE; customers and employees receive 403, and no request field can grant ADMIN. Usernames are trimmed and lowercased (3Ã¢â‚¬â€œ50 letters, digits, underscores, dots, or hyphens). Passwords must contain 8Ã¢â‚¬â€œ128 characters and cannot be blank. Names are trimmed and limited to 100 characters; email must be valid and at most 254 characters. Passwords are hashed before persistence.

Responses contain only `id`, `username`, `firstName`, `lastName`, `email`, and `role`. Passwords, password hashes, and entity/account relationships are excluded.

| Status | Meaning |
| --- | --- |
| `400` | Invalid fields, JSON, or customer ID |
| `401` | Missing/malformed authorization or incorrect credentials; includes Basic challenge |
| `403` | Authenticated caller lacks EMPLOYEE/ADMIN privileges |
| `404` | Customer does not exist, or requested ID belongs to a staff user |
| `409` | Username already registered, including a duplicate insert race |
| `500` | Database failure; SQL/connection details are excluded from the response |

Errors use JSON Problem Details (`status`, `title`, `detail`). Customer lookups never expose staff records as customers. Employee creation is exposed only through the authenticated admin-only endpoint; there is no HTTP endpoint for granting ADMIN. `AuthService.registerAdmin` requires an existing admin actor; the opt-in startup bootstrap creates the first ADMIN through `AuthService.ensureMasterAdmin`.

## Postman and tests

Import [Project_1_Users.postman_collection.json](postman/Project_1_Users.postman_collection.json). Set private employee/admin credentials in local Postman variables, then run the requests in order. The first registration request generates a fresh username and saves `customerId` for subsequent requests. The collection covers registration, duplicate detection, staff/admin reads, denied customer access, missing credentials, missing customer, and validation. It was executed through Newman (the Postman collection CLI runner) against RDS on 2026-12-03: all 17 requests and 28 assertions passed.

`mvn verify` runs the inherited banking tests, updated authentication tests, new user service tests, and HTTP/JPA integration tests. Integration tests initialize the supplied SQL schema in H2 PostgreSQL compatibility mode, validate JPA mappings, exercise real controllers/services and password hashing, and test the ADMIN migration twice for repeatability. They override all datasource settings and disable employee bootstrap, so no RDS connection is made. H2 does not replace a final PostgreSQL/Postman integration check.

Local verification: `mvn verify` passed all 121 tests (including four configuration tests, 22 HTTP/JPA integration tests, and 11 account persistence integration tests), with 100% service line coverage. A standalone controller test verifies that `UserController` handles persistence failures locally without exposing database details. Authentication tests cover invalid user-ID state, duplicate-insert translation, and unrelated persistence failures. Bootstrap tests verify ADMIN creation, simultaneous startups, repeatability, password preservation, staff-route access, and rejection of conflicting non-admin accounts. Account tests exercise service-managed locks and rollback using the repositories directly. The Postman collection includes employee creation, duplicate-username, authentication, and role-denial checks. Set private admin credentials and run the collection in order; it creates an employee before exercising staff reads. Live verification on 2026-12-03 passed all 17 Postman requests and 28 assertions against `http://127.0.0.1:8080` backed by the Project 1 RDS schema. This covered all four user endpoints, role restrictions, missing/incorrect credentials, duplicate usernames, invalid registration, and missing customers. The configured master ADMIN was provisioned through the opt-in startup task; the run also created one fictional test customer and one fictional test employee. Account endpoints were outside this run.

After admin/closure implementation, `mvn verify` with the isolated PostgreSQL tests enabled passed all 147 tests with 100% service line coverage. Both Postman collections also passed against the packaged application and local PostgreSQL: 59 requests and 132 assertions, including all 17 user requests. See [ACCOUNT_API.md](ACCOUNT_API.md#verification) for opt-in PostgreSQL tests and the account/admin collection. The historical RDS result above predates these changes. The closure migration and procedure are now installed in RDS, with startup/JPA validation confirmed on 2026-12-03; the combined RDS Postman run also passed all 59 requests and 132 assertions, including `/close` and `CLOSED`.
