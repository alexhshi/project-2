# Project 1: Spring Boot Banking App

## Current implementation

This repository starts from [Project 0](https://github.com/d4hy/project_0), preserving its Git history. The application now starts a Spring Boot REST server. Customer registration, admin-only employee registration, and staff customer-information views use Spring Data JPA, DTOs, existing password hashing, and EMPLOYEE/ADMIN authorization. Services inject `UserRepository` and `BankAccountRepository` directly, following controller â†’ service â†’ repository. Validation, permissions, transaction boundaries, and account locking belong to the services; there are no active DAO interfaces or adapters. Spring Boot configures the datasource from YAML. Alexander's account HTTP endpoints are integrated with flat response DTOs and local error handlers. Admins can manage all accounts and close zero-balance accounts through a PostgreSQL stored procedure. The closure migration and procedure are installed in the Project 1 RDS schema, and Spring Boot startup/JPA validation passed on 2026-12-03. Both Postman collections also passed against RDS: 59 requests and 132 assertions, including account closure. The requirements below describe the project scope.

- See [the two-person work plan](docs/TEAM_WORK_PLAN.md) for ownership, integration steps, and acceptance checks.
- Follow the training repository's `examples/week_2/springdemo` patterns for REST controllers, services, JPA repositories/entities, and request/response DTOs. The work plan separates inherited features from migration work and new requirements.
- See [user API setup and review instructions](docs/USER_API.md) for database setup, endpoint examples, test coverage, and the Postman collection.
- See [account API instructions](docs/ACCOUNT_API.md) for account applications, employee decisions, balances, transactions, and current permission limits.
- Use the [Project 1 presentation script](docs/PROJECT_1_PRESENTATION_SCRIPT.md) for the 10-minute Postman demonstration, with David presenting first.
- The Maven artifact is named `project_1`; the packaged application is `target/project_1-1.0-SNAPSHOT.jar`.
- Local credentials and build output are excluded. The Spring application reads `.env`, including quoted values; process environment settings take precedence. Reuse the RDS credentials with a separate `project_1` schema to preserve Project 0 data. Schema changes are manual; startup validates the schema.

Configuration uses both files:

- [`src/main/resources/application.yml`](src/main/resources/application.yml) defines Spring settings, defaults, and references such as `${DB_PASSWORD}`. This file belongs in Git.
- `.env` in the project root supplies private values. Copy [`.env.example`](.env.example) to `.env` and fill in your credentials. Keep `.env` out of Git. Process environment variables take precedence over `.env`.

Set shared defaults in YAML and credentials in `.env`; there is no need to duplicate credentials in YAML. Keep `currentSchema=project_1` in `DB_URL` to select Project 1's separate schema. The schema must exist before startup. Master ADMIN creation is disabled unless `BANK_BOOTSTRAP_ENABLED=true`.

`BankConfiguration` reads `bank.bootstrap.enabled`, `bank.bootstrap.username`, and `bank.bootstrap.password` from YAML. The YAML placeholders use `BANK_BOOTSTRAP_ENABLED`, `MASTER_EMPLOYEE_USERNAME`, and `MASTER_EMPLOYEE_PASSWORD` from `.env` or the process environment. The existing variable names are retained, but the master account is now created as ADMIN. Bootstrap verifies an existing ADMIN without resetting its password; a username belonging to another role produces a conflict. Turn bootstrap off after provisioning.

Requires JDK 17+ and Maven. After completing the database setup:

```powershell
mvn verify
java -jar target/project_1-1.0-SNAPSHOT.jar
```

The backend's default base URL is **`http://localhost:8080`** (`http://127.0.0.1:8080` also points to this computer). Running `Main.main()` in IntelliJ or the JAR command above starts the same Spring Boot web server. Once startup succeeds, use these full URLs in Postman:

| Method | Full URL | Access |
| --- | --- | --- |
| POST | `http://localhost:8080/api/v1/customers` | Public customer registration |
| POST | `http://localhost:8080/api/v1/employees` | ADMIN only |
| GET | `http://localhost:8080/api/v1/customers` | EMPLOYEE or ADMIN |
| GET | `http://localhost:8080/api/v1/customers/{customerId}` | EMPLOYEE or ADMIN; replace `{customerId}` with a returned customer ID |

This is a REST backend with no homepage at `/`; opening only `http://localhost:8080` can return 404 even while the server is running. Select the method and full endpoint URL in Postman. `SERVER_PORT` changes the port if configured. Tests use an isolated in-memory database and do not require `.env` or contact RDS.

# Description

Using Spring Boot, create a REST Web App that simulates banking transactions. You are assigned to work in pairs during this project.

## Requirements

- Build the application using Spring Boot
- Ensure a 3 tier structure for the application (Controller, Service, and Repository)
- All interaction by the user should be done through the controller via HTTP Requests, following REST constraints
- Customers of the bank should be able to register with a username and password, and apply to open an account
- Customers should be able to apply for joint accounts (share accounts with other users)
- Once the account is open, customers should be able to withdraw, deposit, and transfer funds between accounts
    - All basic validation should be done, such as preventing users from trying to input negative amounts, overdrawing from accounts, etc.
- Employees of the bank should be able to view all of their customers' information. This includes:
    - Account information
    - Account balances
    - Personal information
- Employees should be able to approve/deny open applications for accounts
- Bank admins should be able to view and edit all accounts. This includes:
    - Approving/denying accounts
    - Withdrawing, depositing, transferring from ALL accounts
    - Cancelling accounts
- Reasonable test coverage for the service layer is expected using JUnit
    - TDD is encouraged
    - Aim for 80% coverage for the service layer
- API testing should be done through Postman
- Create a SQL script that will create all tables necessary for the application to store bank users and account information
    - Inserting sample data is also encouraged for manual testing/presentation purposes
    - Stretch Goal: database includes at least 1 stored procedure that you invoke from the application
- Have your bank application connect to the PostgreSQL AWS RDS using Spring JPA
- The repository layer should use entities and DTOs to prevent circular dependencies with Spring JPA

## Presentation

- You are given 10 minutes to present the application and 5 minutes for any questions, altogether, 15 minutes
- You should not need to show any code during the presentation, it should just be the application running and you narrating over the features you have implemented
