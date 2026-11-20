# Project 0: Console Banking Application

# Description

Using Java 8, create an application that simulates simple banking transactions

## Requirements

- Build the application using Java 8 (or higher if you so choose)
- Ensure a 3 tier structure for the application (Controller, Service, and Repository)
- All interaction by the user should be done through the console using the `Scanner` class in the Controller layer
- Customers of the bank should be able to register with a username and password, and apply to open an account
    - Stretch Goal: Customers should be able to apply for joint accounts (share accounts with other users)
- Once the account is open, customers should be able to withdraw, deposit, and transfer funds between accounts
    - All basic validation should be done, such as preventing users from trying to input negative amounts, overdrawing from accounts, etc.
- Employees of the bank should be able to view all of their customers' information. This includes:
    - Account information
    - Account balances
    - Personal information
- Employees should be able to approve/deny open applications for accounts
- Reasonable test coverage for the service layer is expected using JUnit
    - TDD is encouraged
    - Aim for 80% coverage for the service layer
- Create a SQL script that will create all tables necessary for the application to store bank users and account information
    - Inserting sample data is also encouraged for manual testing/presentation purposes
    - Stretch Goal: database includes at least 1 stored procedure that you invoke from the application
- Have your bank application connect to the PostgreSQL AWS RDS using JDBC and persist data
- The repository layer should follow the DAO design pattern

## Presentation

- You are given 5 minutes to present the application and 5 minutes for any questions, altogether, 10 minutes
- You should not need to show any code during the presentation, it should just be the application running and you narrating over the features you have implemented

## Running this implementation

This is a plain Java console application. It uses `Scanner` for input, JDBC for database access, and the [PostgreSQL JDBC driver](https://jdbc.postgresql.org/download/). Maven builds the project and runs its tests.

### 1. Prepare Java and PostgreSQL

- Use JDK 11 or newer and Maven 3.9 or newer to build and run the tests. The application classes target Java 8; the Mockito test dependency requires Java 11. The current test suite was verified on JDK 25.0.2.
- Create a PostgreSQL database, either on an external server or AWS RDS, and obtain its hostname, database name, username, and password.
- Allow the computer running this application to reach the database. For RDS, configure the instance's network access and security group for your connection.

Run these SQL files, in this order, against your chosen existing PostgreSQL database:

```text
src/main/resources/db/schema.sql
src/main/resources/db/procedures.sql
```

You can run it in an IDE's SQL console or with `psql` from the project root:

```sh
psql -h YOUR_DATABASE_HOST -p 5432 -U YOUR_DATABASE_USERNAME -d YOUR_DATABASE_NAME -W -v ON_ERROR_STOP=1 -f src/main/resources/db/schema.sql -f src/main/resources/db/procedures.sql
```

The scripts create the application's tables, constraints, and joint-account stored procedure. They do not create the database itself or a default employee login. Reapplying `schema.sql` preserves existing account data and adds existing applicants to the ownership table. PostgreSQL 11 or newer is required for stored procedures.

### 2. Configure the connection

Edit the `.env` file in the project root. If it is missing, copy `.env.example` to `.env` first. Replace the placeholders with your database settings:

```dotenv
DB_URL=jdbc:postgresql://your-rds-endpoint:5432/your_database?sslmode=require
DB_USERNAME=your_database_username
DB_PASSWORD=your_database_password

# Banking application login, separate from the PostgreSQL login above.
MASTER_EMPLOYEE_USERNAME=master.employee
MASTER_EMPLOYEE_PASSWORD=your_master_employee_password
```

Use the database hostname in the URL, without an `https://` prefix. Adjust the port and SSL settings to match your database.

The application reads database and master-employee settings only from the required `.env` file using plain Java. Replace the master password placeholder with a private password of 8-128 characters. Each setting uses `KEY=value`, with optional matching single or double quotes around the value. Put comments on their own lines beginning with `#`. Values are literal: variable expansion and inline comments are not supported. `.env` is excluded from version control; share only `.env.example` with its placeholders.

### 3. Build and start

Run these commands from the project root, where `.env` is located:

```sh
mvn clean verify
java -jar target/project_0-1.0-SNAPSHOT.jar
```

The build produces a runnable JAR containing its dependencies. In IntelliJ, you can also run `org.example.Main` with the project root as the working directory.

The home menu lets users register as customers or log in. `ConsoleController` reads menu choices and ordinary fields with `Scanner`. Password prompts use the JDK's `Console.readPassword()` in an interactive terminal so typed or pasted passwords are hidden (no characters or asterisks). This is a deliberate exception to the Scanner-only requirement above: Scanner cannot disable terminal echo. Run the JAR from Windows Terminal/PowerShell for hidden entry. When no Java Console is available, such as some IDE Run consoles or redirected input, the controller displays a visible-input notice and uses Scanner. Employee creation is available only after an employee logs in. New bank accounts remain pending until an employee approves them. Deposits, withdrawals, and transfers require approved accounts. Amounts must be positive and have at most two decimal places, and withdrawals and transfers cannot overdraw an account.

### Optional sample data and presentation reset

Run [sample-data.sql](src/main/resources/db/sample-data.sql) as a SQL script in DBeaver against the same database/schema as the application. It adds two fictional customers, `sample.ava` and `sample.noah`, with four accounts: approved balances of $1,250.00 and $500.00, one pending application, and one denied application. Both application logins use the demo password `SampleBank2026!`; the SQL stores compatible salted PBKDF2 hashes. Re-running preserves existing sample accounts and balances. It does not create the presentation logins.

To restart the presentation, exit the application and execute [reset-presentation.sql](src/main/resources/db/reset-presentation.sql) as a complete SQL script. It replaces `present.employee`, `present.taylor`, `present.david`, and their exclusively owned accounts/ownership links, including practice balances. It then prepares only Taylor (`present.taylor`, password `PresentBank2026!`) and a PENDING application at $0. Create `present.employee` and `present.david` live during the presentation. You can also run `java -cp target/project_0-1.0-SNAPSHOT.jar scripts/ResetPresentation.java` from the project folder; it uses `.env` and prints the current account IDs. It checks roles/emails and refuses accounts involving outside customers. Master and sample logins remain. Repeating the reset restores this starting state; IDs continue increasing. If a SQL script fails and the editor remains in a failed transaction, run `ROLLBACK;` before retrying.

To apply for a joint account, both customers first register. The applicant chooses **6. Apply for a joint account** and enters the other customer's username. Both customers can see the same pending account. Once an employee approves it, either owner can deposit, withdraw, or transfer from its shared balance. Account lists show the applicant and all owner usernames.

### 4. Use the master employee and create staff logins

Start the application normally:

```sh
java -jar target/project_0-1.0-SNAPSHOT.jar
```

Startup creates the configured master employee if that username is unused. The master is a normal `EMPLOYEE` account, not a separate role or a login bypass. Its application password is stored in `bank_users.password_hash` as a salted hash. On later starts, the configured credentials must match the existing employee: startup never resets a password or promotes an existing customer.

Choose home **2. Log in** and enter the private `MASTER_EMPLOYEE_USERNAME` and `MASTER_EMPLOYEE_PASSWORD` from your `.env`. From the employee menu, choose **6. Create an employee login** and answer the new employee's username, password, first name, last name, and email prompts. Registration returns to the employee menu; choose **0** to log out, then home **2** to log in as the new employee. Any logged-in employee can create another employee. Customers and unauthenticated users cannot use this staff-creation flow.

Keep the master credentials private and use a separate demo employee for presentations. Changing only the `.env` password does not reset an existing employee's stored password.

## Database diagram

See the [database ERD](docs/ERD.md) for the tables, fields, keys, and user-to-account relationship defined in the SQL schema.

## Code organization

```text
src/main/java/org/example/
  Main.java       Application startup and dependency wiring
  controller/     Controller layer: Scanner input, menus, and console output
  service/        Service layer: authentication, validation, and banking rules
  repository/     Repository layer: DAO interfaces and JDBC database operations
  entity/         UserEntity, AccountEntity, and their role/status enums
  config/         .env settings and JDBC connections
  exception/      Validation and database error types
  util/           Password hashing
src/main/resources/db/schema.sql
src/main/resources/db/procedures.sql
src/test/java/org/example/
```

### Controller

Package: `org.example.controller`. Class: `ConsoleController`.

This layer reads console input with `Scanner`, displays menus and results, and calls the services.

### Service

Package: `org.example.service`. Classes: `AuthService` and `BankingService`.

This layer handles registration/login, validates amounts, checks roles and account ownership, and applies the banking rules before calling repository methods.

### Repository

Package: `org.example.repository`. Interfaces: `UserDao` and `AccountDao`. JDBC implementations: `JdbcUserDao` and `JdbcAccountDao`.

This layer runs prepared SQL statements, maps database rows to entity objects, controls database transactions, and calls the joint-account stored procedure.

```text
Controller -> Service -> Repository -> PostgreSQL
```

The `org.example.entity` package holds `UserEntity` and `AccountEntity`, which represent rows in `bank_users` and `bank_accounts`. The related `Role` and `AccountStatus` enums are in the same package. These objects are shared by the three layers. `Main` wires the layers together, while `config`, `util`, and `exception` provide supporting classes. Each layer's `package-info.java` documents its responsibility in IntelliJ and Javadoc.

Money uses `BigDecimal`. JDBC operations use prepared statements, and transfers update both accounts in a single database transaction.

## Tests

`mvn clean verify` runs the service-layer tests using JUnit Jupiter 5.10.2 and Maven Surefire 3.2.5, and checks that service-layer line coverage is at least 80% using JaCoCo. The HTML coverage report is generated at `target/site/jacoco/index.html`.

The automated suite contains `AuthServiceTest` and `BankingServiceTest`. These service unit tests use Mockito 5.11.0 through `mockito-junit-jupiter`, with `@ExtendWith(MockitoExtension.class)` and `@Mock` dependencies. They check successful operations and verify that invalid requests do not trigger database writes. They use mocked dependencies and do not connect to a database.

The POM pins Byte Buddy and its agent to 1.17.8 so Mockito's mocks also work when tests run on JDK 25. Both versions are managed together while keeping Mockito 5.11.0 and JUnit 5.10.2.

The latest verification passed all 65 service tests: 21 authentication tests and 44 banking tests, with 100% service-layer line coverage. These cover master-employee bootstrap and employee-creation permissions as well as the banking rules. Run `mvn clean verify` to check the current results and the enforced 80% service line coverage minimum. JDBC repositories, PostgreSQL stored procedures, and console flows can be checked with the separate, manually run live RDS script below.

A separate live AWS RDS smoke test verifies JDBC/TLS connectivity, customer and employee registration/login, account approval/denial, deposits, withdrawals, transfers, ownership and overdraft validation, and rollback after a rejected destination update. Captured Scanner flows verify public employee signup is blocked and cover employee-only creation through employee option 6, employee login, customer/account views, pending applications, approval/denial, and logout, plus customer login/account listing and joint applications. The script also checks the actual joint-owner stored procedure, access and transactions by both owners, rejection of unrelated customers, migration of original owners, and rollback of rejected joint applications. Users, account statuses, ownership, and balances are checked across fresh database connections. The application's three tables and joint-owner procedure have been initialized in the configured RDS database. Live test records are committed only inside a separate temporary schema, which the script removes afterward.

To run the live check again after building the JAR and applying both SQL scripts:

```sh
java -cp target/project_0-1.0-SNAPSHOT.jar scripts/RdsBankingSmokeTest.java
```

The live check uses `.env`, requires permission to create a schema, and exercises committed writes in a separate temporary schema that it removes afterward. It also tests joint ownership, the actual stored-procedure call, and rollback when a co-owner is rejected.

See the [RDS smoke test guide](docs/RDS_SMOKE_TEST.md) for prerequisites, tested scenarios, output and exit codes, isolation, and recovery if cleanup is interrupted. The script also includes class and method Javadoc.

## Presentation walkthrough

Follow [the five-minute presentation guide](docs/PRESENTATION_SCRIPT.md), designed to fit within five minutes with numbered steps and copyable inputs. Prepare Taylor and log in as the private master before presenting, then create one employee and one customer live. Demonstrate registration, personal and joint applications, employee approval/denial and customer details, deposits/withdrawals/transfers, overdraft validation, and a restart showing the second owner's shared balance. Expected final balances are personal A = $55 and joint J = $20.

The isolated rehearsal uses the reset SQL, two real application processes, and a temporary RDS schema. It also checks reset identity/ownership guards and repeated resets, then removes the temporary schema and credentials. Run it after building:

```sh
java -cp target/project_0-1.0-SNAPSHOT.jar scripts/RdsPresentationRehearsal.java
```

See [rehearsal results](docs/PRESENTATION_REHEARSAL_RESULTS.md). These checks verify behavior; the guide's timings are a pacing target for your manual practice.

## Stretch goals

- **Joint accounts:** a customer can apply with another registered customer, and both owners share access after employee approval. The `bank_account_owners` table stores account membership.
- **Stored procedure invoked from Java:** joint-account creation uses JDBC `CallableStatement` to execute `CALL bank_add_joint_owner(?, ?)`. The PostgreSQL procedure validates the pending account and customer, then adds the second owner. Account creation and both ownership links commit or roll back together.
