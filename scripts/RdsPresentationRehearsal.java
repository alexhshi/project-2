import org.example.config.ConnectionFactory;
import org.example.config.DatabaseConfig;
import org.example.config.JdbcConnectionFactory;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Rehearses David's exact presentation through the real packaged Main application.
 *
 * Run from the project root after mvn clean verify:
 * java -cp target/project_1-1.0-SNAPSHOT.jar scripts/RdsPresentationRehearsal.java
 *
 * The configured RDS database is used, but all rehearsal writes are confined to a
 * newly created, verified bank_present_<32 hex> schema. A temporary .env selects
 * only that schema and supplies a generated fixture master, never the real master
 * login. Two child JVMs verify the complete Scanner flow and an actual restart.
 *
 * Finally removes this run's schema, temporary credential file/directory, and its
 * matching recovery marker. Reports are written only after cleanup has been
 * attempted. A PASS result requires verified schema and credential-file removal.
 * Existing application records are never deleted or reset.
 */
public final class RdsPresentationRehearsal {
    private static final String DEMO_PASSWORD = "PresentBank2026!";
    private static final String STAFF = "present.employee";
    private static final String PARTNER = "present.taylor";
    private static final String DAVID = "present.david";
    private final Path root = Paths.get("").toAbsolutePath().normalize();
    private final Path target = root.resolve("target");
    private final Path marker = target.resolve("presentation-rehearsal-schema.txt");
    private final String schema = "bank_present_" + UUID.randomUUID().toString().replace("-", "");
    private final String fixtureMaster = "rehearsal.master";
    private final String fixturePassword = "Rehearsal9!" + UUID.randomUUID().toString().replace("-", "");
    private final DatabaseConfig config = DatabaseConfig.fromDotEnv();
    private final ConnectionFactory base = new JdbcConnectionFactory(config);
    private final List<Check> checks = new ArrayList<>();
    private final List<String> existingNames = new ArrayList<>();
    private final String startedAt = Instant.now().toString();
    private String completedAt;
    private String stage = "preflight";
    private String firstConsole = "";
    private String restartConsole = "";
    private String isolatedUrl;
    private Path fixture;
    private Process activeChild;
    private boolean schemaCreated;
    private boolean ownsSchema;
    private boolean ownsMarker;
    private boolean schemaRemoved;
    private boolean fixtureRemoved = true;
    private boolean markerRemoved = true;
    private boolean namesChecked;
    private boolean idsVerified;
    private boolean restartVerified;
    private int firstProcessExitCode = -1;
    private int restartProcessExitCode = -1;

    public static void main(String[] args) {
        RdsPresentationRehearsal rehearsal = null;
        Throwable failure = null;
        try {
            rehearsal = new RdsPresentationRehearsal();
            rehearsal.run();
        } catch (Throwable problem) {
            failure = problem;
            reportFailure(rehearsal == null ? "loading configuration" : rehearsal.stage, problem);
        } finally {
            if (rehearsal != null) {
                try {
                    rehearsal.cleanup();
                } catch (Throwable cleanupFailure) {
                    if (failure == null) failure = cleanupFailure;
                    else failure.addSuppressed(cleanupFailure);
                    reportFailure("cleanup", cleanupFailure);
                    if (rehearsal.ownsSchema) System.err.println("CLEANUP_SCHEMA=" + rehearsal.schema);
                }
                rehearsal.completedAt = Instant.now().toString();
                try {
                    rehearsal.writeReports(failure);
                } catch (Throwable reportFailure) {
                    if (failure == null) failure = reportFailure;
                    RdsPresentationRehearsal.reportFailure("writing sanitized reports", reportFailure);
                }
            }
        }
        if (failure == null) System.out.println("PASS exact presentation, process restart, and immediate cleanup");
        System.exit(failure == null ? 0 : 1);
    }

    private void run() throws Exception {
        require(Files.isRegularFile(target.resolve("project_1-1.0-SNAPSHOT.jar")), "build the application JAR first");
        require(!Files.exists(marker), "resolve the previous presentation recovery marker first");
        require(!Files.exists(target.resolve("rds-smoke-schema.txt")), "resolve the banking smoke recovery marker first");
        preflight();

        stage = "creating owned rehearsal schema";
        Files.createDirectories(target);
        try (Connection connection = base.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE SCHEMA " + schemaIdentifier());
            schemaCreated = true;
            ownsSchema = true;
        }
        Files.write(marker, schema.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
        ownsMarker = true;
        markerRemoved = false;
        isolatedUrl = isolatedUrl(config.getUrl());
        try (Connection connection = openIsolated(); Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(30);
            for (String name : new String[]{"schema.sql", "procedures.sql", "reset-presentation.sql"}) {
                statement.execute(new String(Files.readAllBytes(root.resolve("src/main/resources/db").resolve(name)),
                        StandardCharsets.UTF_8));
            }
        }
        check("Rehearsal isolation", schema, schema);
        prepareFixture();

        stage = "running exact Scanner presentation in first JVM";
        firstConsole = runMain(presentationInput(), false, 360);
        verifyPresentationConsole();
        verifyDatabaseState();

        stage = "restarting packaged application in a second JVM";
        restartConsole = runMain(lines("2", PARTNER, DEMO_PASSWORD, "1", "0", "0"), true, 120);
        expectInOrder(restartConsole, "Welcome to Console Bank", "Welcome, Taylor.", "Customer menu",
                accountLine(1, 1, PARTNER, "DENIED", "0.00"),
                accountLine(3, 4, DAVID + ", " + PARTNER, "APPROVED", "20.00"),
                "Logged out.", "Goodbye.");
        require(!restartConsole.contains("Account #2 |"), "Taylor cannot see David's personal account");
        require(!restartConsole.contains("Cannot start banking application:"), "restart starts successfully");
        check("Actual JVM restart", "A=55.00; J=20.00; owners preserved",
                "A=55.00; J=20.00; owners preserved");
        restartVerified = true;
        verifyDatabaseState();
        verifyResetSafetyAndRepeatability();
    }

    /** Only read access to ordinary application tables; names are checked without reading personal data. */
    private void preflight() throws Exception {
        try (Connection connection = base.getConnection()) {
            connection.setReadOnly(true);
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(20);
                try (ResultSet rows = statement.executeQuery(
                        "SELECT id, username, password_hash, first_name, last_name, email, role FROM bank_users WHERE FALSE")) {
                    require(!rows.next(), "normal user table readiness");
                }
                try (ResultSet rows = statement.executeQuery(
                        "SELECT id, user_id, balance, status FROM bank_accounts WHERE FALSE")) {
                    require(!rows.next(), "normal account table readiness");
                }
                try (ResultSet rows = statement.executeQuery(
                        "SELECT account_id, user_id FROM bank_account_owners WHERE FALSE")) {
                    require(!rows.next(), "normal ownership table readiness");
                }
                try (ResultSet rows = statement.executeQuery("SELECT EXISTS (SELECT 1 FROM pg_proc "
                        + "WHERE oid = to_regprocedure('bank_add_joint_owner(bigint,bigint)') AND prokind = 'p'), "
                        + "EXISTS (SELECT 1 FROM pg_stat_ssl WHERE pid = pg_backend_pid() AND ssl)")) {
                    require(rows.next() && rows.getBoolean(1) && rows.getBoolean(2),
                            "normal stored procedure and TLS readiness");
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM bank_users WHERE username = ?")) {
                for (String name : new String[]{STAFF, PARTNER, DAVID}) {
                    statement.setString(1, name);
                    try (ResultSet rows = statement.executeQuery()) {
                        if (rows.next()) existingNames.add(name);
                    }
                }
            }
        }
        namesChecked = true;
        check("Rehearsal scope", "all demo writes use a temporary schema", "all demo writes use a temporary schema");
    }

    /** Builds the private child working directory without changing the project's real .env. */
    private void prepareFixture() throws Exception {
        stage = "preparing private child configuration";
        fixture = Files.createTempDirectory(target, "presentation-fixture-").toAbsolutePath().normalize();
        fixtureRemoved = false;
        require(fixture.getParent().equals(target.toAbsolutePath().normalize()), "fixture directory stays under target");
        String settings = env("DB_URL", isolatedUrl) + env("DB_USERNAME", config.getUsername())
                + env("DB_PASSWORD", config.getPassword()) + env("MASTER_EMPLOYEE_USERNAME", fixtureMaster)
                + env("MASTER_EMPLOYEE_PASSWORD", fixturePassword);
        Files.write(fixture.resolve(".env"), settings.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
    }

    private String presentationInput() {
        return lines(
                "2", fixtureMaster, fixturePassword,
                "6", STAFF, DEMO_PASSWORD, "Presentation", "Employee", "staff.presentation@example.com", "0",
                "1", DAVID, DEMO_PASSWORD, "David", "Presenter", "david.presentation@example.com",
                "2", DAVID, DEMO_PASSWORD, "2", "6", PARTNER, "0",
                "2", STAFF, DEMO_PASSWORD, "1", "2", "4", "3", "4", "2", "4", "3", "5", "1", "0",
                "2", DAVID, DEMO_PASSWORD, "3", "2", "100.00", "4", "2", "25.00",
                "5", "2", "3", "20.00", "4", "2", "999.00", "1", "0", "0");
    }

    /** Feeds complete lines to the actual Main process and drains output concurrently. */
    private String runMain(String input, boolean restarting, long timeoutSeconds) throws Exception {
        Path java = Paths.get(System.getProperty("java.home"), "bin", "java.exe");
        if (!Files.isRegularFile(java)) java = Paths.get(System.getProperty("java.home"), "bin", "java");
        require(Files.isRegularFile(java), "Java executable exists");
        ProcessBuilder builder = new ProcessBuilder(java.toString(), "-jar",
                target.resolve("project_1-1.0-SNAPSHOT.jar").toAbsolutePath().toString());
        builder.directory(fixture.toFile());
        builder.redirectErrorStream(true);
        activeChild = builder.start();
        Process process = activeChild;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        AtomicReference<Throwable> readerFailure = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            try (BufferedReader output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = output.readLine()) != null) {
                    captured.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    if (!restarting) progress(line);
                }
            } catch (Throwable failure) {
                readerFailure.set(failure);
            }
        }, "presentation-console-reader");
        reader.setDaemon(true);
        reader.start();
        try {
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                stopChild();
                throw new RehearsalFailure("child application exceeded its time limit");
            }
            reader.join(10000);
            require(!reader.isAlive() && readerFailure.get() == null, "child console captured completely");
            if (restarting) restartProcessExitCode = process.exitValue();
            else firstProcessExitCode = process.exitValue();
            require(process.exitValue() == 0, "child application exited successfully");
            String output = new String(captured.toByteArray(), StandardCharsets.UTF_8);
            require(output.contains("Welcome to Console Bank"), "child application reached its home menu");
            require(!output.contains("Cannot start banking application:")
                    && !output.contains("The database operation could not be completed."),
                    "child application has no startup or database failures");
            require(!output.contains(fixturePassword) && !output.contains(DEMO_PASSWORD), "console does not print passwords");
            activeChild = null;
            return output;
        } finally {
            if (process.isAlive()) stopChild();
        }
    }

    /** Progress labels contain no console contents or credentials. */
    private static void progress(String line) {
        if (line.contains("Joint application submitted for account #3.")) System.out.println("PROGRESS submitted joint application");
        if (line.contains("Account #1 is DENIED.")) System.out.println("PROGRESS employee approval and denial completed");
        if (line.contains("Transferred $20.00 from account #2 to account #3.")) System.out.println("PROGRESS transfer completed; checking balances and validation");
    }

    private void verifyPresentationConsole() {
        expectInOrder(firstConsole,
                "Created employee login for " + STAFF + ".",
                "Created customer login for " + DAVID + ".",
                "Welcome, David.",
                "Application submitted for account #2.",
                "Joint application submitted for account #3.",
                "Customer #1 | " + PARTNER + " | Taylor Partner | taylor.presentation@example.com",
                "Customer #4 | " + DAVID + " | David Presenter | david.presentation@example.com",
                accountLine(2, 4, DAVID, "PENDING", "0.00"),
                accountLine(3, 4, DAVID + ", " + PARTNER, "PENDING", "0.00"),
                accountLine(1, 1, PARTNER, "PENDING", "0.00"),
                accountLine(3, 4, DAVID + ", " + PARTNER, "PENDING", "0.00"),
                "Account #2 is APPROVED.", "Account #3 is APPROVED.", "Account #1 is DENIED.",
                "Deposit complete. Balance: $100.00",
                "Withdrawal complete. Balance: $75.00",
                "Transferred $20.00 from account #2 to account #3.",
                "Insufficient funds.",
                accountLine(2, 4, DAVID, "APPROVED", "55.00"),
                accountLine(3, 4, DAVID + ", " + PARTNER, "APPROVED", "20.00"),
                "Logged out.", "Goodbye.");
        check("Live registrations", "one employee and one customer created through console", "one employee and one customer created through console");
        check("Employee customer account lookup", "David's personal and joint accounts; PENDING at 0.00",
                "David's personal and joint accounts; PENDING at 0.00");
        check("Joint application and employee decisions", "J APPROVED; D DENIED", "J APPROVED; D DENIED");
        check("Deposit and withdrawal", "A=100.00 then 75.00", "A=100.00 then 75.00");
        check("Transfer and overdraft rejection", "A=55.00; J=20.00; rejected request changes neither",
                "A=55.00; J=20.00; rejected request changes neither");
    }

    /** Checks actual saved rows after the console session, and again after the new JVM. */
    private void verifyDatabaseState() throws Exception {
        try (Connection connection = openIsolated(); Statement statement = connection.createStatement()) {
            try (ResultSet users = statement.executeQuery("SELECT id, username, role FROM bank_users ORDER BY id")) {
                String[][] expected = {{"1", PARTNER, "CUSTOMER"}, {"2", fixtureMaster, "EMPLOYEE"},
                        {"3", STAFF, "EMPLOYEE"}, {"4", DAVID, "CUSTOMER"}};
                for (String[] row : expected) {
                    require(users.next() && users.getLong("id") == Long.parseLong(row[0])
                            && row[1].equals(users.getString("username")) && row[2].equals(users.getString("role")),
                            "four expected users and roles persisted");
                }
                require(!users.next(), "only four rehearsal users exist");
            }
            try (ResultSet accounts = statement.executeQuery("SELECT id, user_id, balance, status FROM bank_accounts ORDER BY id")) {
                long[] applicants = {1, 4, 4};
                String[] balances = {"0.00", "55.00", "20.00"};
                String[] statuses = {"DENIED", "APPROVED", "APPROVED"};
                for (int i = 0; i < 3; i++) {
                    require(accounts.next() && accounts.getLong("id") == i + 1
                            && accounts.getLong("user_id") == applicants[i]
                            && accounts.getBigDecimal("balance").compareTo(new BigDecimal(balances[i])) == 0
                            && statuses[i].equals(accounts.getString("status")), "expected final account rows persisted");
                }
                require(!accounts.next(), "only three rehearsal accounts exist");
            }
            try (ResultSet owners = statement.executeQuery(
                    "SELECT account_id, user_id FROM bank_account_owners ORDER BY account_id, user_id")) {
                long[][] expected = {{1, 1}, {2, 4}, {3, 1}, {3, 4}};
                for (long[] row : expected) {
                    require(owners.next() && owners.getLong(1) == row[0] && owners.getLong(2) == row[1],
                            "expected ownership rows persisted");
                }
                require(!owners.next(), "only four rehearsal ownership links exist");
            }
        }
        idsVerified = true;
        check("Saved PostgreSQL records", "4 users; 3 accounts; 4 owner links; D=0.00/A=55.00/J=20.00",
                "4 users; 3 accounts; 4 owner links; D=0.00/A=55.00/J=20.00");
    }

    /** Exercises the reset's guards and repeat behavior only inside our owned schema. */
    private void verifyResetSafetyAndRepeatability() throws Exception {
        stage = "checking reset guards and repeatability";
        String reset = new String(Files.readAllBytes(root.resolve("src/main/resources/db/reset-presentation.sql")),
                StandardCharsets.UTF_8);
        try (Connection connection = openIsolated(); Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(30);
            statement.executeUpdate("UPDATE bank_users SET email='collision@example.invalid' WHERE username='present.employee'");
            expectResetRefused(statement, reset);
            statement.executeUpdate("UPDATE bank_users SET email='staff.presentation@example.com' WHERE username='present.employee'");
            statement.executeUpdate("INSERT INTO bank_account_owners VALUES (3, 2)");
            expectResetRefused(statement, reset);
            statement.executeUpdate("DELETE FROM bank_account_owners WHERE account_id=3 AND user_id=2");
            try (ResultSet rows = statement.executeQuery("SELECT balance FROM bank_accounts WHERE id=3")) {
                require(rows.next() && rows.getBigDecimal(1).compareTo(new BigDecimal("20.00")) == 0,
                        "guard rejection preserves funded account");
            }
            check("Reset guards", "identity collision and outside owner cancel reset", "identity collision and outside owner cancel reset");
            for (int i = 0; i < 2; i++) {
                statement.execute(reset);
                try (ResultSet rows = statement.executeQuery("SELECT "
                        + "(SELECT count(*) FROM bank_users), (SELECT count(*) FROM bank_accounts), "
                        + "(SELECT count(*) FROM bank_account_owners), "
                        + "(SELECT count(*) FROM bank_accounts WHERE balance=0), "
                        + "(SELECT count(*) FROM bank_accounts WHERE status='PENDING'), "
                        + "(SELECT count(*) FROM bank_accounts WHERE status='APPROVED'), "
                        + "(SELECT count(*) FROM bank_users WHERE id=2 AND username='rehearsal.master')")) {
                    require(rows.next() && rows.getInt(1)==2 && rows.getInt(2)==1 && rows.getInt(3)==1
                            && rows.getInt(4)==1 && rows.getInt(5)==1 && rows.getInt(6)==0 && rows.getInt(7)==1,
                            "reset restores Taylor and one pending account and preserves master");
                }
            }
            check("Repeated reset", "Taylor and one pending account; master preserved",
                    "Taylor and one pending account; master preserved");
        }
    }

    private static void expectResetRefused(Statement statement, String reset) throws SQLException {
        boolean refused = false;
        try {
            statement.execute(reset);
        } catch (SQLException failure) {
            refused = "P0001".equals(failure.getSQLState());
            if (!refused) throw failure;
        } finally {
            statement.execute("ROLLBACK");
        }
        require(refused, "unsafe reset is refused");
    }

    private Connection openIsolated() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", config.getUsername());
        properties.setProperty("password", config.getPassword());
        properties.setProperty("connectTimeout", "10");
        properties.setProperty("socketTimeout", "30");
        Connection connection = DriverManager.getConnection(isolatedUrl, properties);
        try {
            require(schema.equals(connection.getSchema()), "rehearsal connection uses only its owned schema");
            return connection;
        } catch (RuntimeException | SQLException failure) {
            try { connection.close(); } catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private void stopChild() throws Exception {
        if (activeChild == null) return;
        if (activeChild.isAlive()) {
            activeChild.destroy();
            if (!activeChild.waitFor(10, TimeUnit.SECONDS)) {
                activeChild.destroyForcibly();
                require(activeChild.waitFor(10, TimeUnit.SECONDS), "child process stopped before cleanup");
            }
        }
        activeChild = null;
    }

    /** Attempts all cleanup steps, keeping the schema marker if database cleanup fails. */
    private void cleanup() throws Exception {
        Exception failure = null;
        try { stopChild(); } catch (Exception problem) { failure = problem; }
        if (ownsSchema) {
            try (Connection connection = base.getConnection(); Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(30);
                statement.executeUpdate("DROP SCHEMA " + schemaIdentifier() + " CASCADE");
                try (PreparedStatement verify = connection.prepareStatement("SELECT 1 FROM pg_namespace WHERE nspname = ?")) {
                    verify.setString(1, schema);
                    try (ResultSet rows = verify.executeQuery()) { require(!rows.next(), "owned schema absent after deletion"); }
                }
                ownsSchema = false;
                schemaRemoved = true;
                System.out.println("PASS rehearsal records and schema deleted immediately");
            } catch (Exception problem) { failure = combine(failure, problem); }
        } else if (!schemaCreated) {
            schemaRemoved = true;
        }
        if (ownsMarker && schemaRemoved) {
            try {
                require(schema.equals(new String(Files.readAllBytes(marker), StandardCharsets.UTF_8)),
                        "recovery marker matches this run");
                Files.delete(marker);
                ownsMarker = false;
                markerRemoved = true;
            } catch (Exception problem) { failure = combine(failure, problem); }
        }
        if (fixture != null) {
            try {
                require(fixture.getParent().equals(target.toAbsolutePath().normalize())
                        && fixture.getFileName().toString().startsWith("presentation-fixture-"),
                        "delete only this run's fixture directory");
                Files.deleteIfExists(fixture.resolve(".env"));
                // No recursive deletion: this directory should contain only its generated .env.
                Files.delete(fixture);
                fixtureRemoved = true;
            } catch (Exception problem) { failure = combine(failure, problem); }
        }
        if (failure != null) throw failure;
        require(schemaRemoved && fixtureRemoved && markerRemoved, "all rehearsal cleanup verified");
        check("Immediate cleanup", "schema, records, fixture credentials, and owned marker removed",
                "schema, records, fixture credentials, and owned marker removed");
    }

    private void writeReports(Throwable failure) throws Exception {
        Files.createDirectories(target);
        boolean passed = failure == null && schemaRemoved && fixtureRemoved && markerRemoved;
        StringBuilder json = new StringBuilder("{\n");
        json.append("  \"status\": ").append(quote(passed ? "PASS" : "FAIL")).append(",\n");
        json.append("  \"startedAt\": ").append(quote(startedAt)).append(",\n");
        json.append("  \"completedAt\": ").append(quote(completedAt)).append(",\n");
        json.append("  \"schema\": ").append(quote(schema)).append(",\n");
        json.append("  \"schemaCreated\": ").append(schemaCreated).append(",\n");
        json.append("  \"schemaRemoved\": ").append(schemaRemoved).append(",\n");
        json.append("  \"fixtureRemoved\": ").append(fixtureRemoved).append(",\n");
        json.append("  \"markerRemoved\": ").append(markerRemoved).append(",\n");
        json.append("  \"plannedUsernamesAvailable\": ").append(namesChecked ? Boolean.toString(existingNames.isEmpty()) : "null").append(",\n");
        json.append("  \"idsVerified\": ").append(idsVerified).append(",\n");
        json.append("  \"processRestartVerified\": ").append(restartVerified).append(",\n");
        json.append("  \"firstProcessExitCode\": ").append(firstProcessExitCode).append(",\n");
        json.append("  \"restartProcessExitCode\": ").append(restartProcessExitCode).append(",\n");
        json.append("  \"existingPlannedUsernames\": [");
        for (int i = 0; i < existingNames.size(); i++) {
            if (i > 0) json.append(", ");
            json.append(quote(existingNames.get(i)));
        }
        json.append("],\n  \"ids\": {\"master\":2,\"employee\":3,\"partner\":1,\"david\":4,\"D\":1,\"A\":2,\"J\":3},\n");
        json.append("  \"checks\": [\n");
        for (int i = 0; i < checks.size(); i++) {
            Check check = checks.get(i);
            if (i > 0) json.append(",\n");
            json.append("    {\"name\":").append(quote(check.name)).append(",\"expected\":")
                    .append(quote(check.expected)).append(",\"actual\":").append(quote(check.actual)).append("}");
        }
        json.append("\n  ]");
        if (failure != null) {
            json.append(",\n  \"failureType\": ").append(quote(failure.getClass().getSimpleName()));
            if (failure instanceof RehearsalFailure) json.append(",\n  \"failure\": ").append(quote(failure.getMessage()));
        }
        json.append("\n}\n");
        Files.write(target.resolve("presentation-rehearsal-result.json"), json.toString().getBytes(StandardCharsets.UTF_8));
        String transcript = "FIRST JVM: preparation and complete presentation\n" + firstConsole
                + "\nSECOND JVM: actual restart and persisted balances\n" + restartConsole;
        Files.write(target.resolve("presentation-rehearsal-console.txt"), redact(transcript).getBytes(StandardCharsets.UTF_8));
    }

    private String redact(String text) {
        for (String secret : Arrays.asList(config.getUrl(), config.getPassword(), config.getUsername(), fixturePassword)) {
            if (secret != null && !secret.isEmpty()) text = text.replace(secret, "[REDACTED]");
        }
        return text;
    }

    private String isolatedUrl(String url) throws Exception {
        int question = url.indexOf('?');
        String path = question < 0 ? url : url.substring(0, question);
        List<String> options = new ArrayList<>();
        if (question >= 0) {
            for (String option : url.substring(question + 1).split("&")) {
                String key = option.split("=", 2)[0];
                if (!option.isEmpty() && !URLDecoder.decode(key, "UTF-8").equals("currentSchema")) options.add(option);
            }
        }
        options.add("currentSchema=" + schema);
        return path + "?" + String.join("&", options);
    }

    private String schemaIdentifier() {
        require(schema.matches("^bank_present_[a-f0-9]{32}$"), "owned schema identifier is safe");
        return "\"" + schema + "\"";
    }

    private static String env(String name, String value) {
        require(!value.contains("\n") && !value.contains("\r"), "configuration values fit one literal line");
        return name + "=\"" + value + "\"\n";
    }

    private static String lines(String... input) { return String.join("\n", input) + "\n"; }

    private static String accountLine(long id, long applicant, String owners, String status, String balance) {
        return "Account #" + id + " | Applicant #" + applicant + " | Owners: " + owners
                + " | " + status + " | Balance: $" + balance;
    }

    private static void expectInOrder(String console, String... expected) {
        int position = 0;
        for (String text : expected) {
            int found = console.indexOf(text, position);
            require(found >= 0, "expected presentation output in order: " + text);
            position = found + text.length();
        }
    }

    private void check(String name, String expected, String actual) {
        require(expected.equals(actual), name);
        checks.add(new Check(name, expected, actual));
        System.out.println("PASS " + name);
    }

    private static Exception combine(Exception first, Exception next) {
        if (first == null) return next;
        first.addSuppressed(next);
        return first;
    }

    private static String quote(String value) {
        if (value == null) return "null";
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\\': out.append("\\\\"); break;
                case '"': out.append("\\\""); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 32) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.append('"').toString();
    }

    private static void require(boolean condition, String label) {
        if (!condition) throw new RehearsalFailure(label);
    }

    private static void reportFailure(String stage, Throwable failure) {
        String state = null;
        Throwable cause = failure;
        for (int i = 0; cause != null && i < 16; i++, cause = cause.getCause()) {
            if (cause instanceof SQLException) {
                String candidate = ((SQLException) cause).getSQLState();
                if (candidate != null && candidate.matches("[A-Z0-9]{5}")) state = candidate;
                break;
            }
        }
        String label = failure instanceof RehearsalFailure ? ": " + failure.getMessage() : "";
        System.err.println("FAIL " + stage + " [" + failure.getClass().getSimpleName()
                + (state == null ? "" : ", SQLState=" + state) + "]" + label);
    }

    /** Stores the name, expected result, and actual result of one console presentation check. */
    private static final class Check {
        private final String name;
        private final String expected;
        private final String actual;
        private Check(String name, String expected, String actual) {
            this.name = name;
            this.expected = expected;
            this.actual = actual;
        }
    }

    /** Marks a failed rehearsal check with a controlled message that can be reported safely. */
    private static final class RehearsalFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private RehearsalFailure(String label) { super(label); }
    }
}
