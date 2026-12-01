package org.example.config;

import java.sql.Connection;
import java.sql.SQLException;

/** Defines how the inherited JDBC repositories request a database connection. */
@FunctionalInterface
public interface ConnectionFactory {
    Connection getConnection() throws SQLException;
}
