import org.example.config.DatabaseConfig;
import org.example.config.JdbcConnectionFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Resets only named demo data and seeds the five-minute walkthrough using .env. */
public final class ResetPresentation {
    public static void main(String[] args) {
        try (Connection connection = new JdbcConnectionFactory(DatabaseConfig.fromDotEnv()).getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(30);
            String sql = new String(Files.readAllBytes(Paths.get(
                    "src/main/resources/db/reset-presentation.sql")), StandardCharsets.UTF_8);
            statement.execute(sql);
            System.out.println("Demo ready: present.taylor and a pending application.");
            System.out.println("Create present.employee and present.david during the presentation.");
            System.out.println("Demo password: PresentBank2026!");
            try (ResultSet rows = statement.executeQuery(
                    "SELECT a.id, u.username, a.status, a.balance FROM bank_accounts a "
                    + "JOIN bank_users u ON u.id = a.user_id "
                    + "WHERE u.username IN ('present.david', 'present.taylor') ORDER BY a.id")) {
                while (rows.next()) {
                    String label = "present.david".equals(rows.getString(2)) ? "A" : "D";
                    System.out.println(label + " = " + rows.getLong(1) + " | " + rows.getString(2)
                            + " | " + rows.getString(3) + " | $" + rows.getBigDecimal(4));
                }
            }
        } catch (Exception failure) {
            System.err.println("Demo reset failed. No automatic retry was attempted.");
            if (failure instanceof SQLException) {
                System.err.println("SQLState: " + ((SQLException) failure).getSQLState());
                if ("P0001".equals(((SQLException) failure).getSQLState())) {
                    System.err.println("Check demo identity collisions or accounts shared with outside customers.");
                }
            }
            System.exit(1);
        }
    }
}
