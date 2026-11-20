package org.example;

import java.io.Console;
import java.util.Scanner;
import org.example.config.ConnectionFactory;
import org.example.config.DatabaseConfig;
import org.example.config.JdbcConnectionFactory;
import org.example.config.MasterEmployeeConfig;
import org.example.controller.ConsoleController;
import org.example.exception.DataAccessException;
import org.example.exception.ValidationException;
import org.example.repository.AccountDao;
import org.example.repository.JdbcAccountDao;
import org.example.repository.JdbcUserDao;
import org.example.repository.UserDao;
import org.example.service.AuthService;
import org.example.service.BankingService;
import org.example.util.PasswordHasher;


public final class Main {
    /**
     * Starts the console controller for customer and employee interactions.
     *
     * @param args standard Java launch arguments; user choices are read by the controller's Scanner
     */
    public static void main(String[] args) {
        try {
            // Read and validate .env, then give those settings to the JDBC connection factory.
            // ConnectionFactory is the interface; JdbcConnectionFactory is its implementation.
            // The factory opens a database connection later when a repository requests one.
            ConnectionFactory connections = new JdbcConnectionFactory(DatabaseConfig.fromDotEnv());
            MasterEmployeeConfig masterEmployee = MasterEmployeeConfig.fromDotEnv();

            // Create the repository layer. Both DAOs use the same connection factory.
            // Each DAO handles SQL and maps database rows to entity objects.
            UserDao users = new JdbcUserDao(connections);
            AccountDao accounts = new JdbcAccountDao(connections);

            // Create the service layer and supply the objects each service needs.
            // AuthService uses the user DAO and PasswordHasher for registration and login.
            AuthService authentication = new AuthService(users, new PasswordHasher());
            // Provision the initial employee from private .env settings before opening public menus.
            // Its password is hashed like every application password, and existing logins are preserved.
            authentication.ensureMasterEmployee(masterEmployee.getUsername(), masterEmployee.getPassword());
            // BankingService uses both DAOs for account rules, ownership, and transactions.
            BankingService banking = new BankingService(users, accounts);

            Console console = System.console();
            // Share the terminal's line-bounded reader with hidden password input.
            // This keeps Scanner from buffering a pasted password before readPassword() runs.
            // IDE consoles and redirected input keep the ordinary System.in Scanner instead.
            try (Scanner scanner = console == null ? new Scanner(System.in) : new Scanner(console.reader())) {
                // Give the controller console input/output and the two business services.
                // Passing these dependencies through constructors connects the three layers.
                ConsoleController controller = new ConsoleController(scanner, System.out, authentication, banking, console);

                // Customers register here; employees log in before creating other employee accounts.
                controller.run();
            }
        } catch (DataAccessException e) {
            // Avoid printing raw driver errors or stack traces that could contain connection details.
            System.err.println("Cannot start banking application: check the database connection and schema setup.");
        } catch (IllegalStateException | ValidationException e) {
            // Report problems such as a missing or invalid .env file on standard error.
            System.err.println("Cannot start banking application: " + e.getMessage());
        }
    }
}
