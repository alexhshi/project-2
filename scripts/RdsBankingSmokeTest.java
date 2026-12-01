import org.example.config.ConnectionFactory;
import org.example.config.DatabaseConfig;
import org.example.config.JdbcConnectionFactory;
import org.example.controller.ConsoleController;
import org.example.exception.DataAccessException;
import org.example.exception.ValidationException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountDao;
import org.example.repository.JdbcAccountDao;
import org.example.repository.JdbcUserDao;
import org.example.repository.UserDao;
import org.example.service.AuthService;
import org.example.service.BankingService;
import org.example.util.PasswordHasher;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Scanner;
import java.util.UUID;

/**
 * Manual integration check for the banking application against its configured
 * PostgreSQL database, normally AWS RDS.
 *
 * <p>This standalone script exercises the real services, JDBC repositories,
 * stored procedure, and Scanner controller. It runs separately from the JUnit
 * suite and is not an entry point for normal banking use or JaCoCo reporting.
 *
 * <p>Run from the project root with JDK 11 or newer after building the application
 * JAR and applying both {@code schema.sql} and {@code procedures.sql}:
 * <pre>{@code
 * java -cp target/project_1-1.0-SNAPSHOT.jar scripts/RdsBankingSmokeTest.java
 * }</pre>
 *
 * <p>Connection settings come only from the required {@code .env} file in the
 * project root. The database user needs access to the application's
 * existing tables and permission to create a schema and its tables and procedure.
 * The preflight also requires a TLS connection.
 *
 * <p>The normal application tables are checked with zero-row, read-only queries.
 * Test writes then use a newly created {@code bank_smoke_<32 hex characters>}
 * schema. Every DAO connection selects and verifies that schema. Test transactions
 * really commit; cleanup removes the schema rather than rolling back the whole run.
 *
 * <p>Cleanup is attempted in {@code finally}, including after failed checks.
 * A forced termination or database/filesystem failure can leave cleanup unfinished.
 * The recovery marker {@code target/rds-smoke-schema.txt} and any printed
 * {@code CLEANUP_SCHEMA} identify this run's schema. Resolve leftover test data
 * before {@code mvn clean}, which deletes the marker. See
 * {@code docs/RDS_SMOKE_TEST.md} for prerequisites, results, and recovery steps.
 */
public final class RdsBankingSmokeTest {
    /** Unique identifier belonging to this run; never taken from user input. */
    private final String schema = "bank_smoke_" + UUID.randomUUID().toString().replace("-", "");
    /** Recovery record written after schema creation and removed after cleanup. */
    private final Path marker = Paths.get("target", "rds-smoke-schema.txt");
    /** Connections using the application's normal database configuration. */
    private final ConnectionFactory base = new JdbcConnectionFactory(DatabaseConfig.fromDotEnv());
    /** Connections restricted to this run's temporary schema. */
    private final ConnectionFactory isolated = this::openIsolatedConnection;
    /** Allows schema deletion only after this process successfully created it. */
    private boolean created;
    /** Prevents cleanup from deleting another run's pre-existing marker. */
    private boolean markerWritten;
    /** Non-secret phase label included in failure messages. */
    private String stage = "loading configuration";

    /**
     * Prepares this run's identifiers and database settings without connecting.
     *
     * @throws IllegalStateException if required connection settings are missing or invalid
     */
    public RdsBankingSmokeTest() { }

    /**
     * Runs the checks and attempts cleanup before terminating the process.
     * Exit code 0 means all checks and cleanup succeeded; 1 means a check,
     * configuration/database operation, or cleanup failed. Intermediate PASS
     * messages alone do not establish that the complete run succeeded.
     *
     * @param args unused; this script has no command-line options
     */
    public static void main(String[] args) {
        RdsBankingSmokeTest test = null;
        int exitCode = 0;
        try {
            test = new RdsBankingSmokeTest();
            test.run();
        } catch (Throwable failure) {
            exitCode = 1;
            reportFailure(test == null ? "loading configuration" : test.stage, failure);
        } finally {
            if (test != null && test.created) {
                try {
                    test.removeOwnedSchema();
                    pass("isolated test schema removed");
                } catch (Throwable cleanupFailure) {
                    exitCode = 1;
                    reportFailure("removing isolated test schema", cleanupFailure);
                    System.err.println("CLEANUP_SCHEMA=" + test.schema);
                }
            }
        }
        if (exitCode == 0) pass("all live PostgreSQL banking checks");
        System.exit(exitCode);
    }

    /**
     * Checks normal-schema readiness, creates isolated fixtures, then exercises
     * authentication, account review, money operations, validation, rollback,
     * committed data after reconnecting, console flows, and joint ownership.
     *
     * @throws Exception if setup, a banking check, or database access fails
     */
    private void run() throws Exception {
        stage = "checking application tables without changing data";
        try (Connection connection = base.getConnection(); Statement statement = connection.createStatement()) {
            connection.setReadOnly(true);
            try (ResultSet ignored = statement.executeQuery("SELECT id, username, password_hash, "
                    + "first_name, last_name, email, role FROM bank_users WHERE FALSE")) {
                require(!ignored.next(), "zero-row user table check");
            }
            try (ResultSet ignored = statement.executeQuery(
                    "SELECT id, user_id, balance, status FROM bank_accounts WHERE FALSE")) {
                require(!ignored.next(), "zero-row account table check");
            }
            try (ResultSet ignored = statement.executeQuery(
                    "SELECT account_id, user_id FROM bank_account_owners WHERE FALSE")) {
                require(!ignored.next(), "zero-row ownership table check");
            }
            try (ResultSet result = statement.executeQuery("SELECT EXISTS (SELECT 1 FROM pg_proc "
                    + "WHERE oid = to_regprocedure('bank_add_joint_owner(bigint,bigint)') AND prokind = 'p'), "
                    + "EXISTS (SELECT 1 FROM pg_stat_ssl WHERE pid = pg_backend_pid() AND ssl)")) {
                result.next();
                require(result.getBoolean(1), "joint-owner stored procedure exists");
                require(result.getBoolean(2), "database connection uses TLS");
            }
        }
        pass("application tables accessible without reading customer records");

        stage = "creating isolated schema";
        require(!Files.exists(marker), "previous smoke marker must be resolved before another run");
        Files.createDirectories(marker.getParent());
        try (Connection connection = base.getConnection(); Statement statement = connection.createStatement()) {
            // No IF NOT EXISTS: this process may clean up only its own successful CREATE.
            statement.executeUpdate("CREATE SCHEMA " + schemaIdentifier());
            created = true;
            Files.write(marker, schema.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
            markerWritten = true;
        }
        stage = "initializing isolated schema";
        try (Connection connection = isolated.getConnection()) {
            applyScripts(connection);
            applyScripts(connection);
        }
        pass("project schema and stored procedure initialized and reapplied in isolation");

        UserDao users = new JdbcUserDao(isolated);
        BankAccountDao accounts = new JdbcAccountDao(isolated);
        AuthService auth = new AuthService(users, new PasswordHasher());
        BankingService bank = new BankingService(users, accounts);
        String password = "Smoke9!" + UUID.randomUUID().toString().replace("-", "");
        stage = "registering and authenticating users";
        UserEntity customer = auth.registerCustomer("smoke.customer1", password,
                "Smoke", "First Customer", "smoke-one@example.invalid");
        UserEntity recipient = auth.registerCustomer("smoke.customer2", password,
                "Smoke", "Second Customer", "smoke-two@example.invalid");
        // Bootstrap a fixture employee inside this run's schema, never from real master credentials.
        UserEntity employee = auth.ensureMasterEmployee("smoke.employee", password);
        String employeeHash = employee.getPasswordHash();
        require(auth.ensureMasterEmployee("smoke.employee", password).getId() == employee.getId(),
                "master employee bootstrap is idempotent");
        reject(() -> auth.ensureMasterEmployee("smoke.employee", "Different9!Password"),
                "bootstrap cannot silently reset an existing employee password");
        reject(() -> auth.ensureMasterEmployee(customer.getUsername(), password),
                "bootstrap cannot promote an existing customer");
        require(employeeHash.equals(users.findById(employee.getId()).get().getPasswordHash()),
                "bootstrap preserves the stored employee hash");
        reject(() -> auth.registerEmployee(customer, "smoke.forbidden.employee", password,
                "Not", "Allowed", "not-allowed@example.invalid"), "customer cannot register employees");
        require(!users.findByUsername("smoke.forbidden.employee").isPresent(),
                "unauthorized employee registration creates no user");
        require(auth.login(customer.getUsername(), password).getId() == customer.getId(), "customer login identity");
        require(auth.login(recipient.getUsername(), password).getRole() == Role.CUSTOMER, "recipient login role");
        require(auth.login(employee.getUsername(), password).getRole() == Role.EMPLOYEE, "employee login role");
        require(!password.equals(users.findById(customer.getId()).get().getPasswordHash()), "password stored as hash");
        reject(() -> auth.login(customer.getUsername(), "incorrect-password"), "wrong password rejected");
        reject(() -> auth.registerCustomer(customer.getUsername(), password,
                "Smoke", "Duplicate", "duplicate@example.invalid"), "duplicate username rejected");
        pass("customer and employee registration and login");

        stage = "applications and employee review";
        BankAccountEntity source = bank.applyForAccount(customer);
        BankAccountEntity destination = bank.applyForAccount(recipient);
        BankAccountEntity denied = bank.applyForAccount(customer);
        require(source.getStatus() == AccountStatus.PENDING, "new application pending");
        require(bank.getPendingApplications(employee).size() == 3, "pending applications visible");
        reject(() -> bank.deposit(customer, source.getId(), money("1")), "pending deposit rejected");
        reject(() -> bank.withdraw(customer, source.getId(), money("1")), "pending withdrawal rejected");
        reject(() -> bank.transfer(customer, source.getId(), destination.getId(), money("1")), "pending transfer rejected");
        reject(() -> bank.reviewApplication(customer, source.getId(), true), "customer approval rejected");
        bank.reviewApplication(employee, source.getId(), true);
        bank.reviewApplication(employee, destination.getId(), true);
        bank.reviewApplication(employee, denied.getId(), false);
        reject(() -> bank.deposit(customer, denied.getId(), money("1")), "denied deposit rejected");
        reject(() -> bank.reviewApplication(employee, denied.getId(), true), "reviewed application stays closed");
        require(bank.getPendingApplications(employee).isEmpty(), "all applications reviewed");
        balance(accounts, denied.getId(), "0.00");
        pass("pending restrictions and employee approval and denial");

        stage = "deposits withdrawals and transfers";
        bank.deposit(customer, source.getId(), money("100.00"));
        bank.withdraw(customer, source.getId(), money("25.00"));
        bank.transfer(customer, source.getId(), destination.getId(), money("20.00"));
        balances(accounts, source, destination);
        pass("committed deposits withdrawals and transfers");

        stage = "invalid operations preserve balances";
        reject(() -> bank.deposit(customer, source.getId(), money("-1")), "negative deposit rejected");
        reject(() -> bank.transfer(customer, source.getId(), destination.getId(), money("-1")), "negative transfer rejected");
        reject(() -> bank.withdraw(customer, source.getId(), money("0")), "zero withdrawal rejected");
        reject(() -> bank.deposit(customer, source.getId(), money("0.001")), "fractional cent rejected");
        reject(() -> bank.withdraw(customer, source.getId(), money("56")), "withdrawal overdraft rejected");
        reject(() -> bank.transfer(customer, source.getId(), destination.getId(), money("56")), "transfer overdraft rejected");
        reject(() -> bank.withdraw(recipient, source.getId(), money("1")), "other customer withdrawal rejected");
        reject(() -> bank.transfer(recipient, source.getId(), destination.getId(), money("1")), "other customer transfer rejected");
        reject(() -> bank.transfer(customer, source.getId(), Long.MAX_VALUE, money("1")), "missing destination rejected");
        reject(() -> bank.transfer(customer, source.getId(), source.getId(), money("1")), "self transfer rejected");
        balances(accounts, source, destination);
        pass("ownership amount and overdraft validation preserve balances");

        stage = "SQL failure rolls back partial transfer";
        try (Connection connection = isolated.getConnection(); Statement statement = connection.createStatement()) {
            // The service accepts this transfer, then the destination UPDATE fails
            // after the source UPDATE. Both balances must be rolled back.
            statement.executeUpdate("ALTER TABLE bank_accounts ADD CONSTRAINT smoke_destination_limit "
                    + "CHECK (id <> " + destination.getId() + " OR balance <= 20.00)");
        }
        try {
            try {
                bank.transfer(customer, source.getId(), destination.getId(), money("1.00"));
                throw new SmokeFailure("destination SQL rejection required");
            } catch (DataAccessException expected) {
                require("23514".equals(sqlState(expected)), "destination CHECK rejected update");
            }
            balances(accounts, source, destination);
        } finally {
            try (Connection connection = isolated.getConnection(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE bank_accounts DROP CONSTRAINT smoke_destination_limit");
            }
        }
        pass("SQL failure rolls back both transfer balances");

        stage = "employee customer and account views";
        List<UserEntity> customers = bank.getCustomers(employee);
        require(customers.size() == 2, "employee sees both customers");
        UserEntity visible = customers.stream().filter(user -> user.getId() == customer.getId()).findFirst()
                .orElseThrow(() -> new SmokeFailure("customer profile visible"));
        require(customer.getUsername().equals(visible.getUsername())
                && customer.getFirstName().equals(visible.getFirstName())
                && customer.getLastName().equals(visible.getLastName())
                && customer.getEmail().equals(visible.getEmail()), "customer personal details match");
        require(bank.getCustomerAccounts(employee, customer.getId()).size() == 2, "employee sees customer accounts");
        require(bank.getCustomerAccounts(employee, recipient.getId()).size() == 1, "employee sees recipient account");
        reject(() -> bank.getCustomers(customer), "customer employee-list access rejected");
        pass("employee customer profiles and account views");

        stage = "committed persistence after reconnect";
        UserDao freshUsers = new JdbcUserDao(isolated);
        BankAccountDao freshAccounts = new JdbcAccountDao(isolated);
        AuthService freshAuth = new AuthService(freshUsers, new PasswordHasher());
        BankingService freshBank = new BankingService(freshUsers, freshAccounts);
        require(freshAuth.login(customer.getUsername(), password).getId() == customer.getId(), "login persists");
        require(freshAccounts.findById(source.getId()).get().getStatus() == AccountStatus.APPROVED, "approval persists");
        require(freshAccounts.findById(denied.getId()).get().getStatus() == AccountStatus.DENIED, "denial persists");
        require(freshBank.getMyAccounts(customer).size() == 2, "account ownership persists");
        balances(freshAccounts, source, destination);
        pass("users statuses ownership and balances persist after reconnect");

        stage = "Scanner console login listing and logout";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        String input = "2\n" + customer.getUsername() + "\n" + password + "\n1\n0\n0\n";
        try (Scanner scanner = new Scanner(input); PrintStream output = new PrintStream(buffer, true, "UTF-8")) {
            new ConsoleController(scanner, output, freshAuth, freshBank).run();
        }
        String console = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        require(console.contains("Customer menu") && console.contains("Balance: $55.00")
                && console.contains("Logged out.") && console.contains("Goodbye."), "console flow complete");
        require(!console.contains(password), "console does not reveal password");
        require(!console.contains("The database operation could not be completed."), "console database operations succeed");
        require(!console.contains("3. Create an employee login"), "public home menu has no employee signup");
        pass("Scanner console login account listing and logout");

        stage = "public home menu rejects employee signup";
        ByteArrayOutputStream publicBuffer = new ByteArrayOutputStream();
        try (Scanner scanner = new Scanner("3\n0\n");
             PrintStream output = new PrintStream(publicBuffer, true, "UTF-8")) {
            new ConsoleController(scanner, output, freshAuth, freshBank).run();
        }
        String publicConsole = new String(publicBuffer.toByteArray(), StandardCharsets.UTF_8);
        require(publicConsole.contains("Choose one of the listed options.")
                && !publicConsole.contains("Username:"), "public menu cannot start employee registration");
        pass("master bootstrap preserves credentials and public employee signup is blocked");

        stage = "Scanner employee registration login and account review";
        BankAccountEntity consoleApproval = freshBank.applyForAccount(customer);
        BankAccountEntity consoleDenial = freshBank.applyForAccount(customer);
        String employeeUsername = "smoke.console.employee";
        ByteArrayOutputStream employeeBuffer = new ByteArrayOutputStream();
        // Log in as the bootstrap employee, create another employee through its protected
        // menu, then log in as that new employee and exercise its account-review flow.
        String employeeInput = "2\n" + employee.getUsername() + "\n" + password
                + "\n6\n" + employeeUsername + "\n" + password
                + "\nConsole\nEmployee\nconsole-employee@example.invalid\n0\n2\n"
                + employeeUsername + "\n" + password + "\n1\n2\n" + customer.getId()
                + "\n3\n4\n" + consoleApproval.getId() + "\n5\n" + consoleDenial.getId()
                + "\n0\n0\n";
        try (Scanner scanner = new Scanner(employeeInput);
             PrintStream output = new PrintStream(employeeBuffer, true, "UTF-8")) {
            new ConsoleController(scanner, output, freshAuth, freshBank).run();
        }
        String employeeConsole = new String(employeeBuffer.toByteArray(), StandardCharsets.UTF_8);
        require(employeeConsole.contains("Created employee login for " + employeeUsername + ".")
                && employeeConsole.contains("Welcome, Console.")
                && employeeConsole.contains("Employee menu"), "authorized employee registration and login use Scanner");
        require(employeeConsole.contains(customer.getUsername())
                && employeeConsole.contains(customer.getFirstName())
                && employeeConsole.contains(customer.getLastName())
                && employeeConsole.contains(customer.getEmail())
                && employeeConsole.contains("Balance: $55.00"), "employee console displays customer details and balance");
        require(employeeConsole.contains("Account #" + consoleApproval.getId() + " is APPROVED.")
                && employeeConsole.contains("Account #" + consoleDenial.getId() + " is DENIED.")
                && employeeConsole.contains("Logged out.") && employeeConsole.contains("Goodbye."),
                "employee console completes application review and logout");
        require(!employeeConsole.contains(password)
                && !employeeConsole.contains("The database operation could not be completed."),
                "employee console succeeds without printing secrets");
        require(freshAuth.login(employeeUsername, password).getRole() == Role.EMPLOYEE,
                "console-created employee login persists");
        require(freshAccounts.findById(consoleApproval.getId()).get().getStatus() == AccountStatus.APPROVED
                && freshAccounts.findById(consoleDenial.getId()).get().getStatus() == AccountStatus.DENIED,
                "employee console review decisions persist");
        pass("Scanner employee registration login views approval denial and logout");

        verifyJointAccounts(auth, bank, accounts, customer, recipient, employee, destination, password);
    }

    /**
     * Exercises the actual PostgreSQL procedure and joint-account access.
     * Rejected co-owners must leave no account or ownership records. Valid owners
     * share one balance, while unrelated customers remain blocked. All deliberate
     * fixture changes, including migration checks, stay in the isolated schema.
     *
     * @param auth real authentication service using isolated JDBC repositories
     * @param bank real banking service using isolated JDBC repositories
     * @param accounts repository used to inspect committed test-account state
     * @param customer original applicant fixture
     * @param coOwner second customer fixture
     * @param employee employee fixture used to approve the joint application
     * @param destination approved recipient fixture holding 20.00 at entry
     * @param password generated application password for test users, not the database password
     * @throws Exception if a joint-account check or database operation fails
     */
    private void verifyJointAccounts(AuthService auth, BankingService bank, BankAccountDao accounts,
                                     UserEntity customer, UserEntity coOwner, UserEntity employee,
                                     BankAccountEntity destination, String password) throws Exception {
        stage = "stored procedure rejects invalid joint owners atomically";
        long originalAccounts = rowCount("bank_accounts");
        long originalOwners = rowCount("bank_account_owners");
        reject(() -> accounts.createJoint(customer.getId(), Long.MAX_VALUE), "missing co-owner rejected");
        reject(() -> accounts.createJoint(customer.getId(), employee.getId()), "employee co-owner rejected");
        reject(() -> accounts.createJoint(customer.getId(), customer.getId()), "same co-owner rejected");
        require(rowCount("bank_accounts") == originalAccounts, "rejected procedure creates no account");
        require(rowCount("bank_account_owners") == originalOwners, "rejected procedure creates no owner link");
        pass("procedure validation rolls back account and ownership creation");

        stage = "joint account creation through JDBC procedure";
        BankAccountEntity joint = bank.applyForJointAccount(customer,
                "  " + coOwner.getUsername().toUpperCase(java.util.Locale.ROOT) + "  ");
        require(joint.getStatus() == AccountStatus.PENDING, "joint application pending");
        require(accounts.isOwner(joint.getId(), customer.getId()), "applicant is an owner");
        require(accounts.isOwner(joint.getId(), coOwner.getId()), "second customer is an owner");
        require(bank.getAccountOwnerUsernames(coOwner, joint.getId()).size() == 2, "two owners visible");
        require(bank.getMyAccounts(customer).stream().anyMatch(a -> a.getId() == joint.getId()), "applicant sees joint account");
        require(bank.getMyAccounts(coOwner).stream().anyMatch(a -> a.getId() == joint.getId()), "co-owner sees joint account");
        reject(() -> bank.deposit(coOwner, joint.getId(), money("1")), "pending co-owner deposit rejected");
        reject(() -> bank.withdraw(coOwner, joint.getId(), money("1")), "pending co-owner withdrawal rejected");
        pass("joint application invokes procedure and is visible to both customers");

        stage = "ownership migration preserves existing joint holders";
        try (Connection connection = isolated.getConnection(); PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM bank_account_owners WHERE account_id = ? AND user_id = ?")) {
            statement.setLong(1, joint.getId());
            statement.setLong(2, customer.getId());
            statement.executeUpdate();
            applyScripts(connection);
        }
        require(accounts.isOwner(joint.getId(), customer.getId()), "legacy applicant ownership backfilled");
        require(accounts.isOwner(joint.getId(), coOwner.getId()), "existing co-owner preserved");
        require(accounts.findOwnerUsernames(joint.getId()).size() == 2, "migration has no duplicate owners");
        pass("ownership migration backfills applicants and preserves joint holders");

        stage = "both owners use the approved shared balance";
        bank.reviewApplication(employee, joint.getId(), true);
        bank.deposit(customer, joint.getId(), money("50.10"));
        bank.withdraw(coOwner, joint.getId(), money("10.05"));
        bank.transfer(coOwner, joint.getId(), destination.getId(), money("5.00"));
        balance(accounts, joint.getId(), "35.05");
        balance(accounts, destination.getId(), "25.00");
        UserEntity outsider = auth.registerCustomer("smoke.outsider", password,
                "Smoke", "Outside Customer", "outsider@example.invalid");
        require(bank.getMyAccounts(outsider).isEmpty(), "outsider cannot see shared accounts");
        reject(() -> bank.withdraw(outsider, joint.getId(), money("1")), "outsider withdrawal rejected");
        reject(() -> bank.transfer(outsider, joint.getId(), destination.getId(), money("1")), "outsider transfer rejected");
        reject(() -> bank.getAccountOwnerUsernames(outsider, joint.getId()), "outsider owner lookup rejected");
        reject(() -> bank.withdraw(coOwner, joint.getId(), money("35.06")), "joint overdraft rejected");
        balance(accounts, joint.getId(), "35.05");
        balance(accounts, destination.getId(), "25.00");
        pass("both owners transact and unrelated customers remain blocked");

        stage = "procedure cannot change owners after approval";
        try (Connection connection = isolated.getConnection()) {
            connection.setAutoCommit(false);
            try (CallableStatement call = connection.prepareCall("CALL bank_add_joint_owner(?, ?)")) {
                call.setLong(1, joint.getId());
                call.setLong(2, outsider.getId());
                try {
                    call.execute();
                    throw new SmokeFailure("approved account rejects additional owner");
                } catch (SQLException expected) {
                    require("P0001".equals(expected.getSQLState()), "procedure checks pending status");
                }
            } finally {
                connection.rollback();
            }
        }
        require(!accounts.isOwner(joint.getId(), outsider.getId()), "rejected owner was not added");
        BankAccountDao fresh = new JdbcAccountDao(isolated);
        require(fresh.isOwner(joint.getId(), coOwner.getId()), "joint ownership survives reconnect");
        balance(fresh, joint.getId(), "35.05");
        pass("joint ownership and balances persist with procedure status checks");

        stage = "joint account console application and shared account listing";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        String input = "2\n" + coOwner.getUsername() + "\n" + password
                + "\n6\n" + customer.getUsername() + "\n1\n0\n0\n";
        try (Scanner scanner = new Scanner(input); PrintStream output = new PrintStream(buffer, true, "UTF-8")) {
            new ConsoleController(scanner, output, auth, bank).run();
        }
        String console = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        require(console.contains("Joint application submitted"), "console submits joint application");
        require(console.contains("Owners: smoke.customer1, smoke.customer2"), "console shows both owners");
        require(console.contains("Balance: $35.05"), "console shows shared balance");
        require(!console.contains(password) && !console.contains("The database operation could not be completed."),
                "joint console succeeds without printing secrets");
        pass("joint application and shared owner display work through Scanner console");
    }

    /**
     * Counts isolated records to detect partial joint-account creation.
     * The table allowlist keeps the SQL identifier under this script's control.
     *
     * @param table either bank_accounts or bank_account_owners
     * @return number of rows in that isolated table
     * @throws SQLException if the count query fails
     */
    private long rowCount(String table) throws SQLException {
        require(table.equals("bank_accounts") || table.equals("bank_account_owners"), "known test table");
        try (Connection connection = isolated.getConnection(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rows.next();
            return rows.getLong(1);
        }
    }

    /**
     * Applies table definitions/backfill followed by the PostgreSQL procedure.
     * The caller supplies an isolated connection. Reapplication checks that setup
     * preserves existing ownership and can be repeated.
     *
     * @param connection connection whose selected schema is the test schema
     * @throws Exception if either SQL file cannot be read or executed
     */
    private static void applyScripts(Connection connection) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(20);
            for (String name : new String[]{"schema.sql", "procedures.sql"}) {
                statement.execute(new String(Files.readAllBytes(Paths.get("src/main/resources/db", name)),
                        StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * Opens a fresh connection and selects and verifies the test schema before
     * returning it to a DAO. A failed isolation check closes the connection.
     *
     * @return connection owned and subsequently closed by the calling DAO
     * @throws SQLException if connecting or selecting/verifying the schema fails
     */
    private Connection openIsolatedConnection() throws SQLException {
        Connection connection = base.getConnection();
        try {
            // Every DAO opens its own connection. Never allow fallback to public tables.
            connection.setSchema(schema);
            if (!schema.equals(connection.getSchema())) throw new SQLException("Isolation failed.", "XX000");
            return connection;
        } catch (SQLException | RuntimeException failure) {
            try { connection.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    /**
     * Drops only the schema successfully created by this process, verifies its
     * absence, and removes the marker only when its contents match this run.
     * A marker failure can occur after the database schema is already gone.
     *
     * @throws Exception if schema cleanup, verification, or marker cleanup fails
     */
    private void removeOwnedSchema() throws Exception {
        if (!created) return;
        try (Connection connection = base.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("DROP SCHEMA " + schemaIdentifier() + " CASCADE");
            try (PreparedStatement verify = connection.prepareStatement("SELECT 1 FROM pg_namespace WHERE nspname = ?")) {
                verify.setString(1, schema);
                try (ResultSet rows = verify.executeQuery()) { require(!rows.next(), "temporary schema removed"); }
            }
            created = false;
        }
        if (markerWritten) {
            require(schema.equals(new String(Files.readAllBytes(marker), StandardCharsets.UTF_8)), "cleanup marker matches own schema");
            Files.delete(marker);
        }
    }

    /**
     * Validates and quotes the generated schema identifier used in DDL.
     *
     * @return quoted identifier with the fixed prefix and 32 hexadecimal characters
     */
    private String schemaIdentifier() {
        require(schema.matches("^bank_smoke_[a-f0-9]{32}$"), "generated schema identifier safe");
        return "\"" + schema + "\"";
    }

    /**
     * Checks the 100.00 deposit, 25.00 withdrawal, and 20.00 transfer scenario.
     *
     * @param accounts isolated repository used to reload both balances
     * @param source source account expected to contain 55.00
     * @param destination recipient account expected to contain 20.00
     */
    private static void balances(BankAccountDao accounts, BankAccountEntity source, BankAccountEntity destination) {
        balance(accounts, source.getId(), "55.00");
        balance(accounts, destination.getId(), "20.00");
    }

    /**
     * Reloads a committed balance and compares its numeric value without rounding.
     *
     * @param accounts isolated repository used for the read
     * @param id test-account identifier
     * @param expected expected decimal amount
     */
    private static void balance(BankAccountDao accounts, long id, String expected) {
        BankAccountEntity account = accounts.findById(id).orElseThrow(() -> new SmokeFailure("persisted account exists"));
        require(account.getBalance().compareTo(money(expected)) == 0, "persisted balance matches");
    }

    /**
     * Creates an exact decimal test amount without floating-point conversion.
     *
     * @param amount decimal amount written as text
     * @return exact BigDecimal value
     */
    private static BigDecimal money(String amount) { return new BigDecimal(amount); }

    /**
     * Requires a business-validation rejection; database failures still propagate.
     *
     * @param operation invalid operation under test
     * @param label non-secret failure explanation if the operation is accepted
     */
    private static void reject(Runnable operation, String label) {
        try { operation.run(); } catch (ValidationException expected) { return; }
        throw new SmokeFailure(label);
    }

    /**
     * Raises a controlled test failure when an expected condition is false.
     *
     * @param condition result of a test assertion
     * @param label non-secret description used in failure output
     */
    private static void require(boolean condition, String label) { if (!condition) throw new SmokeFailure(label); }

    /**
     * Extracts a five-character SQLState from a bounded cause chain.
     *
     * @param failure exception that may wrap a JDBC failure
     * @return SQLState when available and valid, otherwise null
     */
    private static String sqlState(Throwable failure) {
        for (int depth = 0; failure != null && depth < 16; depth++, failure = failure.getCause()) {
            if (failure instanceof SQLException) {
                String state = ((SQLException) failure).getSQLState();
                return state != null && state.matches("[A-Z0-9]{5}") ? state : null;
            }
        }
        return null;
    }

    /**
     * Reports a phase, exception type, optional SQLState, and controlled assertion
     * label. Raw driver messages and stack traces are omitted to keep connection
     * details and credentials out of the output.
     *
     * @param stage non-secret label for the phase that failed
     * @param failure exception or assertion to report
     */
    private static void reportFailure(String stage, Throwable failure) {
        String state = sqlState(failure);
        String label = failure instanceof SmokeFailure ? ": " + failure.getMessage() : "";
        System.err.println("FAIL " + stage + " [" + failure.getClass().getSimpleName()
                + (state == null ? "" : ", SQLState=" + state) + "]" + label);
    }

    /**
     * Prints completion of one check group, or the final successful result.
     *
     * @param label non-secret description of the completed check
     */
    private static void pass(String label) { System.out.println("PASS " + label); }

    /** Assertion with a controlled, non-secret message suitable for console output. */
    private static final class SmokeFailure extends RuntimeException {
        /**
         * Creates an assertion failure without embedding application or database data.
         *
         * @param label controlled description of the failed check
         */
        private SmokeFailure(String label) { super(label); }
    }
}
