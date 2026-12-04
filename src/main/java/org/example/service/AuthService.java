package org.example.service;

import org.example.exception.ValidationException;
import org.example.exception.DuplicateUsernameException;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.UserRepository;
import org.example.util.PasswordHasher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

/**
 * Owns credential validation and hashing independently of HTTP. BasicAuthentication adapts headers
 * to login(), while UserService handles request/response DTOs and customer-information access.
 */
@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordHasher passwords;

    public AuthService(UserRepository users, PasswordHasher passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    /** Public customer registration always chooses CUSTOMER here, regardless of extra request fields. */
    @Transactional
    public UserEntity registerCustomer(String username, String password, String firstName,
                                 String lastName, String email) {
        return register(username, password, firstName, lastName, email, Role.CUSTOMER);
    }

    /**
     * Shared registration steps for customers, employees, and admins. The calling method chooses
     * the role; this helper cleans and validates fields, rejects duplicates, hashes the password,
     * and flushes the insert so database constraint failures are handled here.
     */
    private UserEntity register(String username, String password, String firstName,
                          String lastName, String email, Role role) {
        String normalizedUsername = normalizeUsername(username);
        validateCredentials(normalizedUsername, password);
        String cleanFirstName = requiredText(firstName, "First name", 100);
        String cleanLastName = requiredText(lastName, "Last name", 100);
        String cleanEmail = requiredText(email, "Email", 254);
        // Checks for a basic name@domain.suffix format with no whitespace or extra @ symbols.
        if (!cleanEmail.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new ValidationException("Enter a valid email address.");
        }
        if (users.findByUsername(normalizedUsername).isPresent()) {
            throw new DuplicateUsernameException();
        }
        try {
            //An id of 0 means no database id yet
            return users.saveAndFlush(new UserEntity(0, normalizedUsername, passwords.hash(password),
                    cleanFirstName, cleanLastName, cleanEmail, role));
            // Database constraints are defined in schema.sql.
        } catch (DataIntegrityViolationException exception) {
            // Translate duplicate usernames into an API error; rethrow other database constraint failures.
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                // Checks for a SQL exception with code 23505: a unique constraint violation (duplicate username).
                if (cause instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                    throw new DuplicateUsernameException();
                }
            }
            throw exception;
        }
    }

    /**
     * Gives registration and login the same username format: trimmed and lowercase.
     * Locale.ROOT keeps casing consistent across machines; null becomes empty for validation.
     */
    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Checks the normalized username's allowed characters and length, plus password length
     * and blankness. Passwords are checked without trimming or changing the stored secret.
     */
    private void validateCredentials(String normalizedUsername, String password) {
        if (!normalizedUsername.matches("[a-z0-9_.-]{3,50}")) {
            throw new ValidationException("Username must contain 3-50 letters, digits, dots, underscores, or hyphens.");
        }
        if (password == null || password.length() < 8 || password.length() > 128
                || password.trim().isEmpty()) {
            throw new ValidationException("Password must contain 8-128 characters.");
        }
    }

    /**
     * Validates a required profile field after trimming surrounding whitespace and returns
     * the cleaned value. The label identifies the field in validation errors.
     */
    private String requiredText(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty() || value.trim().length() > maxLength) {
            throw new ValidationException(label + " is required and must be at most " + maxLength + " characters.");
        }
        return value.trim();
    }

    /**
     * The actor must come from authentication, not a request-supplied ID or role.
     * Staff creation is not exposed through a public route.
     */
    @Transactional
    public UserEntity registerEmployee(UserEntity employee, String username, String password, String firstName,
                                       String lastName, String email) {
        if (employee == null) {
            throw new ValidationException("An employee login is required to create another employee.");
        }
        requirePersistedUser(employee);
        if (employee.getRole() == null || !employee.getRole().isStaff()) {
            throw new ValidationException("An employee login is required to create another employee.");
        }
        return register(username, password, firstName, lastName, email, Role.EMPLOYEE);
    }

    /**
     * getId() returns 0 when the entity's internal ID is null. This can first show up when an internal
     * caller or test passes an unsaved UserEntity as the acting employee/admin, or a repository
     * incorrectly returns an unsaved user. A normal missing lookup is Optional.empty(), handled
     * separately; an object without a valid database ID indicates unexpected application state.
     */
    private void requirePersistedUser(UserEntity user) {
        if (user.getId() <= 0) {
            throw new IllegalStateException("A persisted user with a valid database ID is required.");
        }
    }

    /**
     * Creates an additional admin on behalf of an existing authenticated ADMIN.
     * This cannot create the first admin because the caller must already have that role.
     * No public route exposes this operation; employees cannot grant ADMIN.
     * Uses the same private register(..., Role.ADMIN) helper as ensureMasterAdmin().
     */
    @Transactional
    public UserEntity registerAdmin(UserEntity admin, String username, String password, String firstName,
                                    String lastName, String email) {
        if (admin == null) {
            throw new ValidationException("An admin login is required to create another admin.");
        }
        requirePersistedUser(admin);
        if (admin.getRole() != Role.ADMIN) {
            throw new ValidationException("An admin login is required to create another admin.");
        }
        return register(username, password, firstName, lastName, email, Role.ADMIN);
    }

    /**
     * Provisions the first ADMIN through BankConfiguration's explicitly enabled startup task.
     * Calls the private register(..., Role.ADMIN) helper directly: registerAdmin() requires an
     * existing admin actor, which may not exist yet during bootstrap. Both paths share the same
     * validation, password hashing, and persistence logic.
     * Repeated startup verifies the configured ADMIN rather than registering another account,
     * resetting its password, or promoting another role. Credentials come from YAML-resolved settings.
     *
     * The startup runner calls this without an outer transaction. UserRepository.saveAndFlush()
     * runs the insert transaction, allowing a duplicate-insert failure to roll back before the retry lookup.
     * Wrapping this entire retry loop in a default Transactional scope would leave that shared
     * transaction marked rollback-only after an insert failure, even if the exception is caught.
     */
    public UserEntity ensureMasterAdmin(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        validateCredentials(normalizedUsername, password);
        Optional<UserEntity> existing = users.findByUsername(normalizedUsername);
        if (existing.isEmpty()) {
            try {
                return register(normalizedUsername, password, "Master", "Admin",
                        "master-admin@example.invalid", Role.ADMIN);
            } catch (DuplicateUsernameException exception) {
                // The first lookup and insert use separate transactions; transactional does not mean exclusive access.
                // If two app instances start against the same RDS database, the other may insert this username first.
                // Reload after our failed registration so the checks below can verify its ADMIN role and password.
                // Stronger isolation can still require retrying a failed transaction; it would not remove that need.
                existing = users.findByUsername(normalizedUsername);
                if (existing.isEmpty()) {
                    throw exception;
                }
            }
        }
        UserEntity master = existing.get();
        requirePersistedUser(master);
        if (master.getRole() != Role.ADMIN || !passwords.verify(password, master.getPasswordHash())) {
            throw new ValidationException("Master admin setup conflicts with an existing account. "
                    + "The configured .env username must be unused or belong to an ADMIN with the matching password.");
        }
        return master;
    }

    /**
     * Called by BasicAuthentication, not a separate /login route. Missing users and incorrect
     * passwords produce the same message; verification does not update the stored user.
     */
    @Transactional(readOnly = true)
    public UserEntity login(String username, String password) {
        if (username == null || username.trim().isEmpty() || password == null
                || password.isEmpty() || username.trim().length() > 50
                || password.length() > 128) {
            throw new ValidationException("Invalid username or password.");
        }
        Optional<UserEntity> user = users.findByUsername(normalizeUsername(username));
        if (user.isEmpty() || !passwords.verify(password, user.get().getPasswordHash())) {
            throw new ValidationException("Invalid username or password.");
        }
        return user.get();
    }

}
