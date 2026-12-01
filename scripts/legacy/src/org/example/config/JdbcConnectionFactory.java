package org.example.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Opens PostgreSQL connections using database settings already loaded from .env.
 * Implements ConnectionFactory so repositories can request a JDBC Connection.
 */
public final class JdbcConnectionFactory implements ConnectionFactory {
    // Keep the DatabaseConfig object supplied during application startup.
    private final DatabaseConfig config;

    /**
     * Stores the configuration for later use; this constructor does not connect.
     *
     * @param config validated database URL, username, and password
     */
    public JdbcConnectionFactory(DatabaseConfig config) {
        // this.config is the field; config is the constructor's parameter.
        this.config = config;
    }

    /**
     * Opens a fresh connection each time a repository requests one.
     * The calling repository closes it using try-with-resources.
     *
     * @return an open JDBC connection ready for SQL statements
     * @throws SQLException if the JDBC driver cannot open the connection
     */
    @Override
    public Connection getConnection() throws SQLException {
        // Properties is a JDK key/value container created in memory, not a file.
        // Creating this object does not read .env or a .properties file.
        Properties properties = new Properties();


        properties.setProperty("user", config.getUsername());
        properties.setProperty("password", config.getPassword());

        // Limit each socket connection attempt to 10 seconds.
        // Property values are Strings, so the number is written inside quotes.
        properties.setProperty("connectTimeout", "10");

        // Limit waiting for database data to 30 seconds per socket read.
        properties.setProperty("socketTimeout", "30");

        // The URL identifies the PostgreSQL server and database.
        // DriverManager selects the matching JDBC driver and opens the connection
        // using that URL and the credentials/timeouts in the Properties object.
        return DriverManager.getConnection(config.getUrl(), properties);
    }
}
