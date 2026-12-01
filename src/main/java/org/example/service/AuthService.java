package org.example.service;

import org.example.exception.ValidationException;
import org.example.exception.DuplicateUsernameException;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.UserDao;
import org.example.util.PasswordHasher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Optional;

/**
 * Owns credential validation and hashing independently of HTTP. BasicAuthentication adapts headers
 * to login(), while UserService handles request/response DTOs and customer-information access.
 */
@Service
public class AuthService {
    private final UserDao users;
    private final PasswordHasher passwords;

    public AuthService(UserDao users, PasswordHasher passwords) {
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
     * The actor must come from authentication, not a request-supplied ID or role.
     * Staff creation is not exposed through a public route.
     */
    @Transactional
    public UserEntity registerEmployee(UserEntity employee, String username, String password, String firstName,
                                       String lastName, String email) {
        if (employee == null || employee.getId() <= 0 || employee.getRole() == null
                || !employee.getRole().isStaff()) {
            throw new ValidationException("An employee login is required to create another employee.");
        }
        return register(username, password, firstName, lastName, email, Role.EMPLOYEE);
    }

    /**
     * No public route exposes admin creation. Requiring an existing ADMIN means the first admin
     * must be provisioned separately; employees cannot grant this role.
     */
    @Transactional
    public UserEntity registerAdmin(UserEntity admin, String username, String password, String firstName,
                                    String lastName, String email) {
        if (admin == null || admin.getId() <= 0 || admin.getRole() != Role.ADMIN) {
            throw new ValidationException("An admin login is required to create another admin.");
        }
        return register(username, password, firstName, lastName, email, Role.ADMIN);
    }

    /**
     * Repeated startup verifies the configured employee instead of resetting their password or
     * promoting an existing customer. BankConfiguration supplies YAML-resolved credentials.
     */
    public UserEntity ensureMasterEmployee(String username, String password) {
        String normalizedUsername = normalizeUsername(username);
        validateCredentials(normalizedUsername, password);
        Optional<UserEntity> existing = users.findByUsername(normalizedUsername);
        if (!existing.isPresent()) {
            try {
                return register(normalizedUsername, password, "Master", "Employee",
                        "master-employee@example.invalid", Role.EMPLOYEE);
            } catch (ValidationException exception) {
                // Another startup may have created this username after our first lookup.
                // Reuse it only if its employee role and password match the configuration.
                existing = users.findByUsername(normalizedUsername);
                if (!existing.isPresent()) {
                    throw exception;
                }
            }
        }
        UserEntity master = existing.get();
        if (master.getId() <= 0 || master.getRole() != Role.EMPLOYEE
                || !passwords.verify(password, master.getPasswordHash())) {
            throw new ValidationException("Master employee setup conflicts with an existing account. "
                    + "Check the master employee credentials in .env.");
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
        if (!user.isPresent() || !passwords.verify(password, user.get().getPasswordHash())) {
            throw new ValidationException("Invalid username or password.");
        }
        return user.get();
    }

    private UserEntity register(String username, String password, String firstName,
                          String lastName, String email, Role role) {
        String normalizedUsername = normalizeUsername(username);
        validateCredentials(normalizedUsername, password);
        String cleanFirstName = requiredText(firstName, "First name", 100);
        String cleanLastName = requiredText(lastName, "Last name", 100);
        String cleanEmail = requiredText(email, "Email", 254);
        if (!cleanEmail.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new ValidationException("Enter a valid email address.");
        }
        if (users.findByUsername(normalizedUsername).isPresent()) {
            throw new DuplicateUsernameException();
        }
        return users.create(normalizedUsername, passwords.hash(password), cleanFirstName,
                cleanLastName, cleanEmail, role);
    }

    private void validateCredentials(String normalizedUsername, String password) {
        if (!normalizedUsername.matches("[a-z0-9_.-]{3,50}")) {
            throw new ValidationException("Username must contain 3-50 letters, digits, dots, underscores, or hyphens.");
        }
        if (password == null || password.length() < 8 || password.length() > 128
                || password.trim().isEmpty()) {
            throw new ValidationException("Password must contain 8-128 characters.");
        }
    }

    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private String requiredText(String value, String label, int maxLength) {
        if (value == null || value.trim().isEmpty() || value.trim().length() > maxLength) {
            throw new ValidationException(label + " is required and must be at most " + maxLength + " characters.");
        }
        return value.trim();
    }
}
