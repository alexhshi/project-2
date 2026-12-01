# User API setup and review

This implements David's user-side scope on the `David` branch: Spring Boot setup, JPA user persistence, customer registration, staff views of personal information, user DTOs, ADMIN user support, and service tests. Account persistence and joint ownership now also use JPA. Account endpoints/DTOs and admin account operations remain Alexander's work; see the [team work plan](TEAM_WORK_PLAN.md) for current responsibilities.

Services depend directly on `UserRepository` and `BankAccountRepository`; custom DAO interfaces and adapters have been removed. Authentication owns normalization and duplicate-username translation. BankingService owns account rules, row locking/refresh, and atomic write transactions.

## Database and private configuration

The same RDS instance, database, username, and password can be reused from Project 0. Use a separate `project_1` schema to keep Project 0's tables and presentation data separate. A local `.env` has been copied from Project 0 with `currentSchema=project_1` added to its URL. `.env` is ignored by Git; `.env.example` documents the Project 1 schema and optional bootstrap flag.

In DBeaver or another PostgreSQL SQL client, connect to your existing database and:

1. Run [create-project-1-schema.sql](../src/main/resources/db/create-project-1-schema.sql). Your database login needs permission to create schemas.
2. Set the connection's active schema to `project_1`, or execute `SET search_path TO project_1;` in the same SQL session.
3. Run [schema.sql](../src/main/resources/db/schema.sql) in that schema. It creates the user, account, and ownership tables without removing existing data.
4. Only if upgrading tables created with the old schema script, run [001_add_admin_role.sql](../src/main/resources/db/migrations/001_add_admin_role.sql). `CREATE TABLE IF NOT EXISTS` alone does not update an existing role constraint.
5. For the master ADMIN in the new schema, set `BANK_BOOTSTRAP_ENABLED=true` in your private `.env` and supply `MASTER_EMPLOYEE_USERNAME` and `MASTER_EMPLOYEE_PASSWORD`. The variable names are retained for compatibility; the created role is ADMIN. After provisioning, turn the flag off. An existing ADMIN must have matching credentials; an existing EMPLOYEE or CUSTOMER with that username produces a conflict rather than being promoted. Bootstrap is off by default.

The URL format is `jdbc:postgresql://your-endpoint:5432/your_database?sslmode=require&currentSchema=project_1`. The schema must exist before startup. `src/main/resources/application.yml` references `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, preserving the Project 0 variable names. Keep shared settings and defaults in YAML and private values in `.env`. Quoted `.env` values are supported; process environment values override `.env`. No credentials belong in Git or the Postman collection.

Startup uses Hibernate `ddl-auto: validate`, disables automatic SQL initialization, and does not create or migrate tables. The configured RDS database now has the separate `project_1` schema, all three tables, and the ADMIN-capable user role constraint. A Spring Boot startup check against RDS passed with employee bootstrap disabled. HTTP/Postman verification remains pending.

## Build and run

Use JDK 17+ (matching the demo's Java target) and Maven:

```powershell
mvn verify
java -jar target/project_1-1.0-SNAPSHOT.jar
```

This follows Week 2's `springdemo`: Spring Boot 4.2.0, `@RestController`, constructor injection, `@Service`, `@Transactional`, `JpaRepository`, validation, request/response DTOs, and `application.yml`. The existing `org.example.entity.UserEntity` package is retained to avoid breaking the account-side contracts. Unlike the demo's indentation, `spring.jpa` is alongside `spring.datasource` so Hibernate settings take effect.

The REST server listens on `127.0.0.1:8080`. `SERVER_ADDRESS` and `SERVER_PORT` can override it. Employee/admin reads use HTTP Basic credentials verified through the existing PBKDF2 login service on each request. This is a small adapter preserving the inherited access checks, without adding Spring Security or a token/login system. Use HTTPS if exposing the server beyond local development. Request-supplied IDs or role fields never determine the caller's privileges.

## Endpoints

| Method and path | Access | Response |
| --- | --- | --- |
| `POST /api/v1/customers` | Public | `201`, new customer DTO |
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

Registration always assigns CUSTOMER, even if a caller adds a `role` property. Usernames are trimmed and lowercased (3â€“50 letters, digits, underscores, dots, or hyphens). Passwords must contain 8â€“128 characters and cannot be blank. Names are trimmed and limited to 100 characters; email must be valid and at most 254 characters. Passwords are hashed before persistence.

Responses contain only `id`, `username`, `firstName`, `lastName`, `email`, and `role`. Passwords, password hashes, and entity/account relationships are excluded.

| Status | Meaning |
| --- | --- |
| `400` | Invalid fields, JSON, or customer ID |
| `401` | Missing/malformed authorization or incorrect credentials; includes Basic challenge |
| `403` | Authenticated caller lacks EMPLOYEE/ADMIN privileges |
| `404` | Customer does not exist, or requested ID belongs to a staff user |
| `409` | Username already registered, including a duplicate insert race |
| `500` | Database failure; SQL/connection details are excluded from the response |

Errors use JSON Problem Details (`status`, `title`, `detail`). Customer lookups never expose staff records as customers. Public API endpoints for granting staff/admin roles are deliberately absent. `AuthService.registerAdmin` requires an existing admin actor; the opt-in startup bootstrap creates the first ADMIN through `AuthService.ensureMasterAdmin`.

## Postman and tests

Import [Project_1_Users.postman_collection.json](postman/Project_1_Users.postman_collection.json). Set private employee/admin credentials in local Postman variables, then run the requests in order. The first registration request generates a fresh username and saves `customerId` for subsequent requests. The collection covers registration, duplicate detection, staff/admin reads, denied customer access, missing credentials, missing customer, and validation. It has not been executed against RDS.

`mvn verify` runs the inherited banking tests, updated authentication tests, new user service tests, and HTTP/JPA integration tests. Integration tests initialize the supplied SQL schema in H2 PostgreSQL compatibility mode, validate JPA mappings, exercise real controllers/services and password hashing, and test the ADMIN migration twice for repeatability. They override all datasource settings and disable employee bootstrap, so no RDS connection is made. H2 does not replace a final PostgreSQL/Postman integration check.

Local verification: `mvn verify` passed all 113 tests (including four configuration tests, 17 HTTP/JPA integration tests, and 11 account persistence integration tests), with 100% service line coverage. Authentication tests cover invalid user-ID state, duplicate-insert translation, and unrelated persistence failures. Bootstrap tests verify ADMIN creation, simultaneous startups, repeatability, password preservation, staff-route access, and rejection of conflicting non-admin accounts. Account tests exercise service-managed locks and rollback using the repositories directly. The Postman collection parses successfully but has not been run against the live database.

After configuring RDS, manually check registration and employee/admin views through Postman. The previous console rehearsal and JDBC smoke scripts are historical and do not validate this REST application; Spring Boot's executable JAR uses nested dependencies, so the old `java -cp ...jar scripts/...java` commands are not applicable.
