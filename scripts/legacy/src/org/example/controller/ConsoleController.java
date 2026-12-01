package org.example.controller;

import org.example.exception.DataAccessException;
import org.example.exception.ValidationException;
import org.example.entity.BankAccountEntity;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.service.AuthService;
import org.example.service.BankingService;

import java.io.Console;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

/**
 * Archived Project 0 controller, excluded from the Spring Boot build and REST routes.
 * AccountEntity references were renamed to BankAccountEntity only to keep this source compatible
 * with the current shared classes when compiling legacy scripts separately.
 *
 * Controller layer: reads user choices through Scanner and displays console results.
 * A real terminal's Console hides passwords; other prompts continue to use Scanner.
 * Calls AuthService for registration/login and BankingService for account operations.
 * The services enforce business rules, and repositories perform the database work.
 */
public class ConsoleController {
    // Main supplies the console Scanner and closes it when the application finishes.
    private final Scanner scanner;
    // Normally System.out; a different PrintStream can capture output during a manual check.
    private final PrintStream out;
    // Null for IDE/redirected input, where the JDK cannot disable terminal echo.
    private final Console console;
    private final AuthService authService;
    private final BankingService bankingService;

    /**
     * Receives the input, output, and services created by the application's startup code.
     * Supplying dependencies through the constructor connects this controller to the services.
     *
     * @param scanner source of complete lines of user input
     * @param out destination for prompts and results
     * @param authService service that registers users and verifies login credentials
     * @param bankingService service that applies account and transaction rules
     */
    public ConsoleController(Scanner scanner, PrintStream out,
                             AuthService authService, BankingService bankingService) {
        this(scanner, out, authService, bankingService, null);
    }

    /**
     * Also accepts a terminal for hidden password entry. When present, scanner must
     * use console.reader() so it cannot read ahead into the next password line.
     * A null console keeps redirected/manual-check input on the supplied Scanner.
     */
    public ConsoleController(Scanner scanner, PrintStream out,
                             AuthService authService, BankingService bankingService, Console console) {
        this.scanner = scanner;
        this.out = out;
        this.authService = authService;
        this.bankingService = bankingService;
        this.console = console;
    }

    /** Shows the home menu until the user chooses Exit or the input stream ends. */
    public void run() {
        out.println("Welcome to Console Bank");
        try {
            // This flag controls the home menu. Returning from a role menu shows home again.
            boolean running = true;
            while (running) {
                // Employee creation is available only after an employee logs in.
                // The initial master employee is prepared from .env before this controller starts.
                out.println("\n1. Register as a customer\n2. Log in\n0. Exit");
                try {
                    // readChoice() parses a number; the switch chooses the matching action.
                    switch (readChoice()) {
                        case 1:
                            registerCustomer();
                            break;
                        case 2:
                            logIn();
                            break;
                        case 0:
                            // End the while loop after leaving this switch.
                            running = false;
                            break;
                        default:
                            out.println("Choose one of the listed options.");
                    }
                } catch (ValidationException e) {
                    // Show an actionable input/business-rule error, then continue the menu.
                    out.println(e.getMessage());
                } catch (DataAccessException e) {
                    // Show a generic database error instead of raw SQL/driver details.
                    databaseError();
                }
            }
            out.println("Goodbye.");
        } catch (EndOfInputException e) {
            // EOF from any nested prompt reaches here, allowing a clean application exit.
            out.println("\nInput closed. Goodbye.");
        }
    }

    /** Public registration always creates a customer; staff setup requires an employee login. */
    private void registerCustomer() {
        // Collect all fields here; the service validates them and hashes the password.
        String username = readLine("Username: ");
        String password = readPassword("Password (at least 8 characters): ");
        String firstName = readLine("First name: ");
        String lastName = readLine("Last name: ");
        String email = readLine("Email: ");
        // The returned entity represents the user saved by the service and repository.
        UserEntity user = authService.registerCustomer(username, password, firstName, lastName, email);
        out.println("Created customer login for " + user.getUsername() + ".");
        out.println("Log in to apply for a bank account.");
    }

    /** Reads staff details, hides the password when possible, and supplies the authenticated employee. */
    private void registerEmployee(UserEntity employee) {
        // employee is the current staff member authorizing creation, not the new user.
        out.println("Create an employee login");
        String username = readLine("Username: ");
        String password = readPassword("Password (at least 8 characters): ");
        String firstName = readLine("First name: ");
        String lastName = readLine("Last name: ");
        String email = readLine("Email: ");
        // AuthService checks the current employee's role before saving the new employee.
        UserEntity user = authService.registerEmployee(employee, username, password, firstName, lastName, email);
        out.println("Created employee login for " + user.getUsername() + ".");
    }

    /** Authenticates a user and opens the menu matching the stored role. */
    private void logIn() {
        String username = readLine("Username: ");
        String password = readPassword("Password: ");
        // AuthService loads the user and verifies the entered password against its stored hash.
        UserEntity user = authService.login(username, password);
        out.println("Welcome, " + user.getFirstName() + ".");
        // The role comes from the authenticated user, rather than a role chosen at this prompt.
        // The master employee uses the same EMPLOYEE role and menu as other employees.
        if (user.getRole() == Role.EMPLOYEE) {
            employeeMenu(user);
        } else {
            customerMenu(user);
        }
    }

    /** Handles account actions for the logged-in customer until logout or EOF. */
    private void customerMenu(UserEntity customer) {
        // Repeat this menu after each operation; option 0 returns to the home menu.
        while (true) {
            out.println("\nCustomer menu\n1. View my accounts\n2. Apply for an account"
                    + "\n3. Deposit\n4. Withdraw\n5. Transfer\n6. Apply for a joint account\n0. Log out");
            try {
                switch (readChoice()) {
                    case 1:
                        // Includes single/joint accounts and applications awaiting review.
                        printAccounts(customer, bankingService.getMyAccounts(customer));
                        break;
                    case 2:
                        // Creation submits a pending application; it does not approve the account.
                        BankAccountEntity account = bankingService.applyForAccount(customer);
                        out.println("Application submitted for account #" + account.getId()
                                + ". An employee must approve it before transactions are available.");
                        break;
                    case 3:
                        deposit(customer);
                        break;
                    case 4:
                        withdraw(customer);
                        break;
                    case 5:
                        transfer(customer);
                        break;
                    case 6:
                        applyForJointAccount(customer);
                        break;
                    case 0:
                        out.println("Logged out.");
                        // return exits this method; break would only exit the switch.
                        return;
                    default:
                        out.println("Choose one of the listed options.");
                }
            } catch (ValidationException e) {
                // For example, an overdraft or an attempt to change someone else's account.
                out.println(e.getMessage());
            } catch (DataAccessException e) {
                databaseError();
            }
        }
    }

    /** Handles staff views, application decisions, and creation of other employee logins. */
    private void employeeMenu(UserEntity employee) {
        while (true) {
            out.println("\nEmployee menu\n1. View customers\n2. View a customer's accounts"
                    + "\n3. View pending applications\n4. Approve an application"
                    + "\n5. Deny an application\n6. Create an employee login\n0. Log out");
            try {
                switch (readChoice()) {
                    case 1:
                        // Display customer details selected by the service.
                        printCustomers(bankingService.getCustomers(employee));
                        break;
                    case 2:
                        // Ask for a customer USER ID, not a bank account ID.
                        printAccounts(employee, bankingService.getCustomerAccounts(employee,
                                readId("Customer ID: ")));
                        break;
                    case 3:
                        // Pending applications include both single-owner and joint accounts.
                        printAccounts(employee, bankingService.getPendingApplications(employee));
                        break;
                    case 4:
                        // true means approve; false in option 5 means deny.
                        reviewApplication(employee, true);
                        break;
                    case 5:
                        reviewApplication(employee, false);
                        break;
                    case 6:
                        // Pass the current employee so AuthService can enforce staff-only creation.
                        registerEmployee(employee);
                        break;
                    case 0:
                        out.println("Logged out.");
                        // Return through logIn() to the home menu without closing the application.
                        return;
                    default:
                        out.println("Choose one of the listed options.");
                }
            } catch (ValidationException e) {
                out.println(e.getMessage());
            } catch (DataAccessException e) {
                databaseError();
            }
        }
    }

    /** Submits a joint application naming another existing customer. */
    private void applyForJointAccount(UserEntity customer) {
        String otherUsername = readLine("Other customer's existing username: ");
        // The service resolves the username to a user ID and requests an account with both owners.
        BankAccountEntity account = bankingService.applyForJointAccount(customer, otherUsername);
        out.println("Joint application submitted for account #" + account.getId()
                + ". An employee must approve it before either customer can make transactions.");
    }

    /** Reads the destination account and amount, then displays the saved balance. */
    private void deposit(UserEntity customer) {
        long accountId = readId("Account ID: ");
        BigDecimal amount = readAmount();
        // The service checks ownership/approval/amount; the repository commits the balance change.
        BankAccountEntity account = bankingService.deposit(customer, accountId, amount);
        out.println("Deposit complete. Balance: $" + money(account.getBalance()));
    }

    /** Requests a withdrawal; the service and repository prevent an overdraft. */
    private void withdraw(UserEntity customer) {
        long accountId = readId("Account ID: ");
        BigDecimal amount = readAmount();
        BankAccountEntity account = bankingService.withdraw(customer, accountId, amount);
        out.println("Withdrawal complete. Balance: $" + money(account.getBalance()));
    }

    /** Collects the source, recipient, and amount for a transfer between accounts. */
    private void transfer(UserEntity customer) {
        long sourceId = readId("Your source account ID: ");
        long destinationId = readId("Recipient account ID: ");
        BigDecimal amount = readAmount();
        // The sender must own the source. The recipient account can belong to another customer.
        // Both balance changes are performed in one repository transaction.
        bankingService.transfer(customer, sourceId, destinationId, amount);
        out.println("Transferred $" + money(amount) + " from account #" + sourceId
                + " to account #" + destinationId + ".");
    }

    /** Reads the pending account ID and passes the employee's approval/denial decision. */
    private void reviewApplication(UserEntity employee, boolean approve) {
        long accountId = readId("Pending account ID: ");
        // The service requires an employee and a pending application before requesting the update.
        BankAccountEntity account = bankingService.reviewApplication(employee, accountId, approve);
        out.println("Account #" + account.getId() + " is " + account.getStatus() + ".");
    }

    /** Displays customer personal details while leaving password hashes out of the output. */
    private void printCustomers(List<UserEntity> customers) {
        if (customers.isEmpty()) {
            out.println("No customers found.");
            return;
        }
        // Each entity represents one customer returned by the employee-only service operation.
        for (UserEntity customer : customers) {
            out.println("Customer #" + customer.getId() + " | " + customer.getUsername()
                    + " | " + customer.getFirstName() + " " + customer.getLastName()
                    + " | " + customer.getEmail());
        }
    }

    /** Displays account details for the current customer or employee. */
    private void printAccounts(UserEntity actor, List<BankAccountEntity> accounts) {
        if (accounts.isEmpty()) {
            out.println("No accounts found.");
            return;
        }
        for (BankAccountEntity account : accounts) {
            // The service checks viewing permissions and returns all owners, including joint owners.
            // String.join() turns the username list into text such as "alice, bob".
            String owners = String.join(", ", bankingService.getAccountOwnerUsernames(actor, account.getId()));
            // Applicant is the original creator; Owners is the complete current membership list.
            out.println("Account #" + account.getId() + " | Applicant #" + account.getUserId()
                    + " | Owners: " + owners
                    + " | " + account.getStatus() + " | Balance: $" + money(account.getBalance()));
        }
    }

    /** Parses a whole-number menu choice; the calling switch checks which numbers are supported. */
    private int readChoice() {
        try {
            return Integer.parseInt(readLine("Choose an option: ").trim());
        } catch (NumberFormatException e) {
            // Convert a parsing failure into the friendly error handled by the menu loops.
            throw new ValidationException("Enter a menu option as a whole number.");
        }
    }

    /** Reads a positive long ID for either a user or account, depending on the supplied prompt. */
    private long readId(String prompt) {
        try {
            long id = Long.parseLong(readLine(prompt).trim());
            // Reuse the same error handler for zero/negative IDs and text that cannot be parsed.
            if (id <= 0) {
                throw new NumberFormatException();
            }
            return id;
        } catch (NumberFormatException e) {
            throw new ValidationException("Enter a positive whole-number ID.");
        }
    }

    /** Parses a decimal dollar amount without the precision loss of converting through double. */
    private BigDecimal readAmount() {
        try {
            // Services check positivity, decimal places, and balance limits after parsing succeeds.
            return new BigDecimal(readLine("Amount: $").trim());
        } catch (NumberFormatException e) {
            throw new ValidationException("Enter an amount such as 25.00.");
        }
    }

    /** Displays a prompt and returns one complete input line, without trimming it. */
    private String readLine(String prompt) {
        out.print(prompt);
        // Make the prompt visible before waiting for input; print() does not add a newline.
        out.flush();
        // EOF means there are no more lines (for example, closed or redirected input).
        if (!scanner.hasNextLine()) {
            // The outer catch in run() handles this even when a nested role menu is active.
            throw new EndOfInputException();
        }
        // Reading complete lines avoids mixing nextInt()/nextLine() newline behavior.
        // Values are left intact; numeric helpers trim their own input.
        return scanner.nextLine();
    }

    /** Hides typed/pasted passwords in a terminal; reports when visible Scanner input is necessary. */
    private String readPassword(String prompt) {
        if (console == null) {
            out.println("Password input is visible in this console. Use Windows Terminal to hide it.");
            return readLine(prompt);
        }
        out.print(prompt);
        out.flush();
        // The terminal disables echo until Enter: neither characters nor asterisks appear.
        char[] characters = console.readPassword();
        if (characters == null) {
            throw new EndOfInputException();
        }
        try {
            // Existing authentication methods accept String; preserve spaces in the password.
            return new String(characters);
        } finally {
            // Clear the temporary array; the String passed to the service is managed by the JVM.
            Arrays.fill(characters, '\0');
        }
    }

    /** Formats an already validated dollar value with two decimal places and no exponent notation. */
    private String money(BigDecimal amount) {
        // This formats values such as 10 as "10.00"; it does not convert dollars into cents.
        return amount.setScale(2).toPlainString();
    }

    /** Shows a generic database failure message instead of exposing the underlying driver details. */
    private void databaseError() {
        out.println("The database operation could not be completed. Check the connection and try again.");
    }

    /** Internal signal used to unwind nested prompts when input ends. */
    private static class EndOfInputException extends RuntimeException {
        // Serialization version identifier for this exception class.
        private static final long serialVersionUID = 1L;
    }
}
