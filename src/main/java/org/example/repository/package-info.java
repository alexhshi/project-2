/**
 * Repository layer: defines DAO contracts and implements PostgreSQL access with JDBC.
 * {@link org.example.repository.UserDao} and {@link org.example.repository.AccountDao}
 * are implemented by {@link org.example.repository.JdbcUserDao} and
 * {@link org.example.repository.JdbcAccountDao}. The JDBC implementations handle
 * prepared SQL statements, result mapping, transactions, and stored-procedure calls.
 */
package org.example.repository;
