package org.example.repository;

import org.example.config.ConnectionFactory;
import org.example.exception.DataAccessException;
import org.example.exception.ValidationException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Repository-layer implementation of BankAccountDao using JDBC and PostgreSQL.
 * Each method prepares its SQL directly. Write methods manage their own
 * connection, commit, and rollback so their complete database flow is visible.
 * BankingService checks caller permissions; this DAO rechecks current status
 * and balances while account rows are locked.
 */
public final class JdbcAccountDao implements BankAccountDao {
    private static final String COLUMNS = "id, user_id, balance, status";
    // Largest balance supported by NUMERIC(19, 2).
    private static final BigDecimal MAX_BALANCE = new BigDecimal("99999999999999999.99");
    private final ConnectionFactory connectionFactory;

    /** Receives the JDBC connection factory supplied during application startup. */
    public JdbcAccountDao(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    /** Creates a pending account and its applicant's ownership link together. */
    @Override
    public BankAccountEntity create(long userId) {
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                BigDecimal balance = new BigDecimal("0.00");
                long accountId;
                String insertSql = "INSERT INTO bank_accounts (user_id, balance, status) VALUES (?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(
                        insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    // Parameter numbers match the ? placeholders from left to right.
                    statement.setLong(1, userId);
                    statement.setBigDecimal(2, balance);
                    statement.setString(3, AccountStatus.PENDING.name());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("No generated account ID was returned.");
                        }
                        accountId = keys.getLong(1);
                    }
                }

                // The original applicant must also have an ownership link.
                String ownerSql = "INSERT INTO bank_account_owners (account_id, user_id) VALUES (?, ?)";
                try (PreparedStatement owner = connection.prepareStatement(ownerSql)) {
                    owner.setLong(1, accountId);
                    owner.setLong(2, userId);
                    owner.executeUpdate();
                }

                // Save both inserts before returning the account.
                connection.commit();
                return new BankAccountEntity(accountId, userId, balance, AccountStatus.PENDING);
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not create the account application.", exception);
        }
    }

    /** Creates a pending joint account using the actual PostgreSQL stored procedure. */
    @Override
    public BankAccountEntity createJoint(long applicantId, long jointOwnerId) {
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                BigDecimal balance = new BigDecimal("0.00");
                long accountId;
                String insertSql = "INSERT INTO bank_accounts (user_id, balance, status) VALUES (?, ?, ?)";
                try (PreparedStatement statement = connection.prepareStatement(
                        insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    // Parameter numbers match the ? placeholders from left to right.
                    statement.setLong(1, applicantId);
                    statement.setBigDecimal(2, balance);
                    statement.setString(3, AccountStatus.PENDING.name());
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("No generated account ID was returned.");
                        }
                        accountId = keys.getLong(1);
                    }
                }

                // The original applicant must also have an ownership link.
                String ownerSql = "INSERT INTO bank_account_owners (account_id, user_id) VALUES (?, ?)";
                try (PreparedStatement owner = connection.prepareStatement(ownerSql)) {
                    owner.setLong(1, accountId);
                    owner.setLong(2, applicantId);
                    owner.executeUpdate();
                }

                // Use this same transaction for the procedure that adds the second owner.
                try (CallableStatement statement = connection.prepareCall("CALL bank_add_joint_owner(?, ?)")) {
                    statement.setLong(1, accountId);
                    statement.setLong(2, jointOwnerId);
                    statement.execute();
                } catch (SQLException exception) {
                    // The procedure uses P0001 for invalid co-owners or application status.
                    if ("P0001".equals(exception.getSQLState())) {
                        throw new ValidationException("A joint account requires a different registered customer "
                                + "as its co-owner and a pending application.");
                    }
                    throw exception;
                }

                connection.commit();
                return new BankAccountEntity(accountId, applicantId, balance, AccountStatus.PENDING);
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not create the joint account application.", exception);
        }
    }

    /** Checks membership for either the original applicant or a joint owner. */
    @Override
    public boolean isOwner(long accountId, long userId) {
        // SELECT 1 only checks whether a matching ownership row exists.
        String sql = "SELECT 1 FROM bank_account_owners WHERE account_id = ? AND user_id = ?";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, accountId);
            statement.setLong(2, userId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not check account ownership.", exception);
        }
    }

    /** Loads all owner usernames for an account in alphabetical order. */
    @Override
    public List<String> findOwnerUsernames(long accountId) {
        String sql = "SELECT u.username FROM bank_users u JOIN bank_account_owners o "
                + "ON o.user_id = u.id WHERE o.account_id = ? ORDER BY u.username";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, accountId);
            try (ResultSet rows = statement.executeQuery()) {
                List<String> owners = new ArrayList<>();
                while (rows.next()) {
                    owners.add(rows.getString("username"));
                }
                return owners;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not load account owners.", exception);
        }
    }

    /** Returns an account by ID, or an empty Optional when no row matches. */
    @Override
    public Optional<BankAccountEntity> findById(long id) {
        String sql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE id = ?";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                // mapAccount() at the bottom converts the current row into an entity.
                return resultSet.next() ? Optional.of(mapAccount(resultSet)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not find the account.", exception);
        }
    }

    /** Loads every account owned by this customer, including joint accounts. */
    @Override
    public List<BankAccountEntity> findByUserId(long userId) {
        // Ownership comes from the join table, not just the original applicant column.
        String sql = "SELECT a.id, a.user_id, a.balance, a.status FROM bank_accounts a "
                + "JOIN bank_account_owners o ON o.account_id = a.id WHERE o.user_id = ? ORDER BY a.id";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                List<BankAccountEntity> accounts = new ArrayList<>();
                while (resultSet.next()) {
                    accounts.add(mapAccount(resultSet));
                }
                return accounts;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not load the customer's accounts.", exception);
        }
    }

    /** Loads the pending applications available for employee review. */
    @Override
    public List<BankAccountEntity> findPending() {
        String sql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE status = ? ORDER BY id";
        try (Connection connection = connectionFactory.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, AccountStatus.PENDING.name());
            try (ResultSet resultSet = statement.executeQuery()) {
                List<BankAccountEntity> accounts = new ArrayList<>();
                while (resultSet.next()) {
                    accounts.add(mapAccount(resultSet));
                }
                return accounts;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not load account applications.", exception);
        }
    }

    /** Approves or denies a pending application while holding its row lock. */
    @Override
    public BankAccountEntity updateStatus(long accountId, AccountStatus status) {
        if (status != AccountStatus.APPROVED && status != AccountStatus.DENIED) {
            throw new ValidationException("An application must be approved or denied.");
        }
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                // Read the latest status and keep the row locked until commit or rollback.
                BankAccountEntity account;
                String accountSql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE id = ? FOR UPDATE";
                try (PreparedStatement statement = connection.prepareStatement(accountSql)) {
                    statement.setLong(1, accountId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ValidationException("Account " + accountId + " was not found.");
                        }
                        account = mapAccount(resultSet);
                    }
                }
                if (account.getStatus() != AccountStatus.PENDING) {
                    throw new ValidationException("That account application has already been reviewed.");
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE bank_accounts SET status = ? WHERE id = ?")) {
                    statement.setString(1, status.name());
                    statement.setLong(2, accountId);
                    statement.executeUpdate();
                }
                connection.commit();
                return new BankAccountEntity(account.getId(), account.getUserId(), account.getBalance(), status);
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not review the account application.", exception);
        }
    }

    /** Deposits an exact positive amount using the account's locked current balance. */
    @Override
    public BankAccountEntity deposit(long accountId, BigDecimal amount) {
        BigDecimal cents = validateAmount(amount);
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                BankAccountEntity account;
                // FOR UPDATE reads and locks this account row until commit or rollback,
                // even after the query's ResultSet and statement close.
                // Competing updates or locking reads wait, preventing simultaneous deposits
                // from overwriting each other's balance changes.
                // This SELECT does not change the balance; the UPDATE below does that.
                String accountSql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE id = ? FOR UPDATE";
                try (PreparedStatement statement = connection.prepareStatement(accountSql)) {
                    statement.setLong(1, accountId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ValidationException("Account " + accountId + " was not found.");
                        }
                        account = mapAccount(resultSet);
                    }
                }
                if (account.getStatus() != AccountStatus.APPROVED) {
                    throw new ValidationException("Only approved accounts can receive or send funds.");
                }
                BigDecimal newBalance = account.getBalance().add(cents);
                if (newBalance.compareTo(MAX_BALANCE) > 0) {
                    throw new ValidationException("The resulting balance exceeds the account balance limit.");
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE bank_accounts SET balance = ? WHERE id = ?")) {
                    statement.setBigDecimal(1, newBalance);
                    statement.setLong(2, accountId);
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The locked account could not be updated.");
                    }
                }
                connection.commit();
                return new BankAccountEntity(account.getId(), account.getUserId(), newBalance, account.getStatus());
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not deposit funds.", exception);
        }
    }

    /** Withdraws money after checking the locked account is approved and has enough funds. */
    @Override
    public BankAccountEntity withdraw(long accountId, BigDecimal amount) {
        BigDecimal cents = validateAmount(amount);
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                BankAccountEntity account;
                String accountSql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE id = ? FOR UPDATE";
                try (PreparedStatement statement = connection.prepareStatement(accountSql)) {
                    statement.setLong(1, accountId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ValidationException("Account " + accountId + " was not found.");
                        }
                        account = mapAccount(resultSet);
                    }
                }
                if (account.getStatus() != AccountStatus.APPROVED) {
                    throw new ValidationException("Only approved accounts can receive or send funds.");
                }
                // Recheck funds after locking; another transaction may have changed the balance.
                if (account.getBalance().compareTo(cents) < 0) {
                    throw new ValidationException("Insufficient funds.");
                }
                BigDecimal newBalance = account.getBalance().subtract(cents);

                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE bank_accounts SET balance = ? WHERE id = ?")) {
                    statement.setBigDecimal(1, newBalance);
                    statement.setLong(2, accountId);
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The locked account could not be updated.");
                    }
                }
                connection.commit();
                return new BankAccountEntity(account.getId(), account.getUserId(), newBalance, account.getStatus());
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not withdraw funds.", exception);
        }
    }

    /** Updates both balances on one connection, committing or rolling back them together. */
    @Override
    public void transfer(long fromAccountId, long toAccountId, BigDecimal amount) {
        BigDecimal cents = validateAmount(amount);
        if (fromAccountId == toAccountId) {
            throw new ValidationException("Choose two different accounts for a transfer.");
        }
        try (Connection connection = connectionFactory.getConnection()) {
            // Keep all statements in this operation in one transaction.
            connection.setAutoCommit(false);
            try {
                // Lock the lower ID first even when money moves in the opposite direction.
                // Consistent lock ordering avoids opposite transfers each holding the other's row.
                long lowerId = Math.min(fromAccountId, toAccountId);
                long upperId = Math.max(fromAccountId, toAccountId);
                BankAccountEntity lower;
                BankAccountEntity upper;
                String lockSql = "SELECT " + COLUMNS + " FROM bank_accounts WHERE id = ? FOR UPDATE";
                try (PreparedStatement statement = connection.prepareStatement(lockSql)) {
                    statement.setLong(1, lowerId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ValidationException("Account " + lowerId + " was not found.");
                        }
                        lower = mapAccount(resultSet);
                    }
                    // The first row stays locked even after its ResultSet closes.
                    statement.setLong(1, upperId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ValidationException("Account " + upperId + " was not found.");
                        }
                        upper = mapAccount(resultSet);
                    }
                }

                // Restore the requested direction after acquiring the locks in ID order.
                BankAccountEntity source = lower.getId() == fromAccountId ? lower : upper;
                BankAccountEntity destination = lower.getId() == toAccountId ? lower : upper;
                if (source.getStatus() != AccountStatus.APPROVED
                        || destination.getStatus() != AccountStatus.APPROVED) {
                    throw new ValidationException("Only approved accounts can receive or send funds.");
                }
                if (source.getBalance().compareTo(cents) < 0) {
                    throw new ValidationException("Insufficient funds.");
                }
                BigDecimal destinationBalance = destination.getBalance().add(cents);
                if (destinationBalance.compareTo(MAX_BALANCE) > 0) {
                    throw new ValidationException("The resulting balance exceeds the account balance limit.");
                }

                String updateSql = "UPDATE bank_accounts SET balance = ? WHERE id = ?";
                try (PreparedStatement statement = connection.prepareStatement(updateSql)) {
                    statement.setBigDecimal(1, source.getBalance().subtract(cents));
                    statement.setLong(2, source.getId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The locked account could not be updated.");
                    }

                    // If the destination update fails, the catch below also rolls back the debit.
                    statement.setBigDecimal(1, destinationBalance);
                    statement.setLong(2, destination.getId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The locked account could not be updated.");
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                // Undo the operation if SQL execution or a validation check fails.
                try {
                    connection.rollback();
                } catch (SQLException rollbackException) {
                    // Keep the original failure and attach any rollback failure to it.
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw new DataAccessException("Could not transfer funds.", exception);
        }
    }

    /** Validates the amount and returns an exact two-decimal-place value. */
    private static BigDecimal validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new ValidationException("Amount must be greater than zero.");
        }
        if (amount.compareTo(MAX_BALANCE) > 0) {
            throw new ValidationException("Amount exceeds the account balance limit.");
        }
        try {
            // Forbid rounding: 1.000 can become 1.00 exactly, but 1.001 is rejected.
            return amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new ValidationException("Amount must have no more than two decimal places.");
        }
    }

    /** Converts the current ResultSet row into an BankAccountEntity after the caller calls next(). */
    private static BankAccountEntity mapAccount(ResultSet resultSet) throws SQLException {
        // user_id identifies the original applicant; all owners are in bank_account_owners.
        return new BankAccountEntity(resultSet.getLong("id"), resultSet.getLong("user_id"),
                resultSet.getBigDecimal("balance"),
                AccountStatus.valueOf(resultSet.getString("status")));
    }
}
