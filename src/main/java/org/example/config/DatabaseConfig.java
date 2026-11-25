package org.example.config;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

/**
 * Loads and validates the database connection settings using only the JDK.
 * Values come only from a local .env file in the working directory.
 * Final fields keep the validated settings immutable.
 * JDBC connections are opened separately by JdbcConnectionFactory.
 * Used by inherited JDBC scripts; Spring Boot reads database settings through application.yml.
 */
public final class DatabaseConfig {
    // These are PostgreSQL connection credentials, separate from banking user logins.
    private final String url;
    private final String username;
    private final String password;

    /**
     * Stores settings after the loading methods have validated them.
     * Keeping this constructor private directs callers through that validation.
     *
     * @param url PostgreSQL JDBC connection URL
     * @param username database login name
     * @param password database login password
     */
    private DatabaseConfig(String url, String username, String password) {
        // "this.url" is this object's field; "url" is the argument supplied to the constructor.
        // These assignments copy the three supplied values into the new configuration object.
        this.url = url;
        this.username = username;
        this.password = password;
    }

    /**
     * Loads database settings only from .env in the process's working directory.
     *
     * @return validated database settings
     * @throws IllegalStateException if settings are missing, invalid, or unreadable
     */
    public static DatabaseConfig fromDotEnv() {
        // Paths.get() is a static JDK method. It returns a Path describing where .env is located.
        Path envFilePath = Paths.get(".env");

        // Call our load() method with this file path and return the object it creates.
        return load(envFilePath);
    }

    /**
     * Reads and validates settings from the supplied .env file.
     * Package-private access keeps file-specific loading inside the config package.
     *
     * @param file path to the required .env file
     * @return immutable settings ready for the JDBC connection factory
     * @throws IllegalStateException if file parsing, reading, or validation fails
     */
    static DatabaseConfig load(Path file) {
        // The shared parser reads .env using the same literal-value rules for all settings.
        Map<String, String> settings = DotEnv.load(file);

        // The shared required() helper rejects missing or blank values without exposing secrets.
        String url = DotEnv.required(settings, "DB_URL");
        String username = DotEnv.required(settings, "DB_USERNAME");
        String password = DotEnv.required(settings, "DB_PASSWORD");

        // startsWith() checks the beginning of the URL; ! means "not".
        boolean hasPostgresJdbcPrefix = url.startsWith("jdbc:postgresql://");
        if (!hasPostgresJdbcPrefix) {
            throw new IllegalStateException("DB_URL must start with jdbc:postgresql://.");
        }

        // Detect the sample text shipped in .env.example rather than attempting to use it.
        boolean hasExampleEndpoint = url.contains("your-rds-endpoint");
        boolean hasExampleUsername = username.equals("your_database_username");
        boolean hasExamplePassword = password.equals("your_database_password");
        if (hasExampleEndpoint || hasExampleUsername || hasExamplePassword) {
            throw new IllegalStateException("Replace the database placeholders in .env before starting.");
        }

        // "new" calls the private constructor above to create a DatabaseConfig instance.
        // "return" gives that finished object back to the code that called load().
        return new DatabaseConfig(url, username, password);
    }

    /**
     * Returns the JDBC connection URL.
     * @return the configured PostgreSQL JDBC URL
     */
    public String getUrl() {
        // Give the caller the URL already stored in this configuration object.
        return url;
    }

    /**
     * Returns the database login name.
     * @return the configured database username
     */
    public String getUsername() {
        // Give the caller the database username stored in this object.
        return username;
    }

    /**
     * Returns the password used by the JDBC connection factory for authentication.
     * @return the configured database password
     */
    public String getPassword() {
        // Give the calling Java code the stored password so JDBC can authenticate.
        return password;
    }
}
