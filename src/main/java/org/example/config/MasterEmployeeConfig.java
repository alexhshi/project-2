package org.example.config;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.Map;

/**
 * Loads the banking application's initial employee credentials only from .env.
 * These credentials are separate from the PostgreSQL login in DatabaseConfig.
 * AuthService hashes the password before saving the master employee in bank_users.
 * Retained from the console application; Spring Boot uses BankConfiguration for this setup.
 */
public final class MasterEmployeeConfig {
    private final String username;
    private final String password;

    private MasterEmployeeConfig(String username, String password) {
        this.username = username;
        this.password = password;
    }

    /** Loads and validates the master employee settings in the working directory's .env. */
    public static MasterEmployeeConfig fromDotEnv() {
        return load(Paths.get(".env"));
    }

    static MasterEmployeeConfig load(Path file) {
        // Reuse the same parser as DatabaseConfig, including quoted literal values.
        Map<String, String> settings = DotEnv.load(file);
        String username = DotEnv.required(settings, "MASTER_EMPLOYEE_USERNAME")
                .trim().toLowerCase(Locale.ROOT);
        String password = DotEnv.required(settings, "MASTER_EMPLOYEE_PASSWORD");

        // Match the username rules used for application user registration.
        if (!username.matches("[a-z0-9_.-]{3,50}")) {
            throw new IllegalStateException("MASTER_EMPLOYEE_USERNAME must contain 3-50 letters, digits, "
                    + "dots, underscores, or hyphens.");
        }
        if (password.length() < 8 || password.length() > 128) {
            throw new IllegalStateException("MASTER_EMPLOYEE_PASSWORD must contain 8-128 characters.");
        }
        if (password.equals("your_master_employee_password")) {
            throw new IllegalStateException("Replace MASTER_EMPLOYEE_PASSWORD in .env before starting.");
        }
        return new MasterEmployeeConfig(username, password);
    }

    /** Returns the normalized application username used for the master employee. */
    public String getUsername() {
        return username;
    }

    /** Returns the password for bootstrap verification and password hashing. */
    public String getPassword() {
        return password;
    }
}
