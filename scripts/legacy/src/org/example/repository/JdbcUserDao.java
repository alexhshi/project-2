package org.example.repository;

import org.example.config.ConnectionFactory;
import org.example.exception.DataAccessException;
import org.example.exception.ValidationException;
import org.example.entity.Role;
import org.example.entity.UserEntity;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Repository-layer implementation of UserDao using JDBC and PostgreSQL.
 * Saves and loads banking application users; registration and login rules
 * belong to AuthService. Database connection settings come from the factory.
 */
public final class JdbcUserDao implements UserDao {
    // Reuse the same column list in SELECT queries so mapUser() receives every user field.
    private static final String COLUMNS =
            "id, username, password_hash, first_name, last_name, email, role";

    // Store a factory, not an open connection. Each operation requests its own connection.
    private final ConnectionFactory connectionFactory;

    /**
     * Receives the connection factory created and supplied by Main.
     *
     * @param connectionFactory factory used to open database connections
     */
    public JdbcUserDao(ConnectionFactory connectionFactory) {
        // Save the supplied factory for the repository methods below.
        this.connectionFactory = connectionFactory;
    }

    /**
     * Inserts a banking user and returns a UserEntity containing the database-generated ID.
     * The password must already be hashed by the service before this method is called.
     *
     * @param username application login name
     * @param passwordHash password hash to store, not the plaintext password
     * @param firstName user's first name
     * @param lastName user's last name
     * @param email user's email address
     * @param role CUSTOMER or EMPLOYEE
     * @return the saved user's data, including its generated ID
     * @throws ValidationException if the insert violates a uniqueness constraint
     * @throws DataAccessException if another database operation fails
     */
    @Override
    public UserEntity create(String username, String passwordHash, String firstName, String lastName,
                       String email, Role role) {
        // Remove surrounding spaces and lowercase consistently, independent of the OS locale.
        String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);

        // Each ? is a parameter whose value is supplied below, separately from SQL text.
        // The ID is omitted because PostgreSQL generates it.
        String sql = "INSERT INTO bank_users "
                + "(username, password_hash, first_name, last_name, email, role) "
                + "VALUES (?, ?, ?, ?, ?, ?)";

        // Try-with-resources closes the statement and connection, even when an error occurs.
        // RETURN_GENERATED_KEYS asks the driver to make generated values available afterward.
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            // JDBC parameter positions start at 1 and follow the order of the ? placeholders.
            statement.setString(1, normalizedUsername);
            statement.setString(2, passwordHash);
            statement.setString(3, firstName);
            statement.setString(4, lastName);
            statement.setString(5, email);
            // name() converts the enum to its database text, such as "CUSTOMER".
            statement.setString(6, role.name());

            // Execute the INSERT after all six parameters have been supplied.
            statement.executeUpdate();

            // The generated-key ResultSet is also closed automatically by its own try block.
            try (ResultSet keys = statement.getGeneratedKeys()) {
                // A ResultSet starts before its first row; next() moves onto that row if present.
                if (!keys.next()) {
                    throw new SQLException("No generated user ID was returned.");
                }
                // Column 1 contains the generated ID. Combine it with the inserted values.
                return new UserEntity(keys.getLong(1), normalizedUsername, passwordHash,
                        firstName, lastName, email, role);
            }
        } catch (SQLException exception) {
            // PostgreSQL SQLState 23505 means a unique constraint was violated.
            // A duplicate username is reported as a validation error to the caller.
            if ("23505".equals(exception.getSQLState())) {
                throw new ValidationException("That username is already registered.");
            }
            // Wrap other SQL failures in our application exception, preserving the original cause.
            throw new DataAccessException("Could not create the user.", exception);
        }
    }

    /**
     * Finds a user by its normalized application login name.
     *
     * @param username login name to look up
     * @return the matching user, or Optional.empty() when no user matches
     * @throws DataAccessException if the database lookup fails
     */
    @Override
    public Optional<UserEntity> findByUsername(String username) {
        // COLUMNS supplies the selected fields; ? receives the username below.
        String sql = "SELECT " + COLUMNS + " FROM bank_users WHERE username = ?";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // Normalize lookups the same way as inserts so case and surrounding spaces agree.
            statement.setString(1, username.trim().toLowerCase(Locale.ROOT));

            // executeQuery() runs a SELECT and returns its rows as a ResultSet.
            try (ResultSet resultSet = statement.executeQuery()) {
                // If next() finds a row, map it to a UserEntity and wrap it in Optional.
                // Otherwise return an empty Optional to represent "user not found".
                return resultSet.next() ? Optional.of(mapUser(resultSet)) : Optional.empty();
            }
        } catch (SQLException exception) {
            // A failed query is different from a successful query that finds no user.
            throw new DataAccessException("Could not find the user.", exception);
        }
    }

    /**
     * Finds a user by its database ID.
     *
     * @param id user ID to look up
     * @return the matching user, or Optional.empty() when no user matches
     * @throws DataAccessException if the database lookup fails
     */
    @Override
    public Optional<UserEntity> findById(long id) {
        String sql = "SELECT " + COLUMNS + " FROM bank_users WHERE id = ?";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            // Bind a Java long to the ID parameter, matching the database's BIGINT type.
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                // A primary-key lookup returns at most one user row.
                return resultSet.next() ? Optional.of(mapUser(resultSet)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not find the user.", exception);
        }
    }

    /**
     * Loads customer users for employee views, ordered by user ID.
     * The service layer checks that the caller is an employee.
     *
     * @return customer users, or an empty list when none exist
     * @throws DataAccessException if the database query fails
     */
    @Override
    public List<UserEntity> findCustomers() {
        // Filter by role so employee users are excluded from the customer list.
        String sql = "SELECT " + COLUMNS + " FROM bank_users WHERE role = ? ORDER BY id";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, Role.CUSTOMER.name());
            try (ResultSet resultSet = statement.executeQuery()) {
                // Collect every matching row. With no rows, this list stays empty.
                List<UserEntity> customers = new ArrayList<>();
                while (resultSet.next()) {
                    // mapUser() converts the current row; next() advances on the next iteration.
                    customers.add(mapUser(resultSet));
                }
                return customers;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not load customers.", exception);
        }
    }

    /**
     * Converts the current database row into a UserEntity object.
     * The caller must move the ResultSet onto a row before calling this helper.
     *
     * @param resultSet query results positioned on the user row to read
     * @return a UserEntity containing the current row's values
     * @throws SQLException if a column cannot be read
     */
    private static UserEntity mapUser(ResultSet resultSet) throws SQLException {
        // Read columns by name using the Java type appropriate for each value.
        // Role.valueOf() turns stored text such as "CUSTOMER" back into a Role enum.
        return new UserEntity(resultSet.getLong("id"), resultSet.getString("username"),
                resultSet.getString("password_hash"), resultSet.getString("first_name"),
                resultSet.getString("last_name"), resultSet.getString("email"),
                Role.valueOf(resultSet.getString("role")));
    }
}
