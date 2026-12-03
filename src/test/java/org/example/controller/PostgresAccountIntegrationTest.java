package org.example.controller;

import org.example.entity.AccountStatus;
import org.example.entity.BankAccountEntity;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ValidationException;
import org.example.repository.BankAccountRepository;
import org.example.repository.UserRepository;
import org.example.service.BankingService;
import org.example.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Opt-in: BANK_TEST_POSTGRES_URL must select a dedicated disposable test database, never RDS data. */
@EnabledIfEnvironmentVariable(named = "BANK_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.*")
@SpringBootTest(properties = {
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/schema.sql",
        "bank.bootstrap.enabled=false"
})
@AutoConfigureMockMvc
class PostgresAccountIntegrationTest {
    private static final String PASSWORD = "postgres-test:password";
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private BankAccountRepository accounts;
    @Autowired private BankingService banking;
    @Autowired private PasswordHasher passwords;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactions;
    private UserEntity alice;
    private UserEntity bob;
    private UserEntity admin;
    private UserEntity employee;

    @DynamicPropertySource
    static void postgres(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("BANK_TEST_POSTGRES_URL"));
        properties.add("spring.datasource.username",
                () -> System.getenv().getOrDefault("BANK_TEST_POSTGRES_USERNAME", "postgres"));
        properties.add("spring.datasource.password",
                () -> System.getenv().getOrDefault("BANK_TEST_POSTGRES_PASSWORD", ""));
    }

    @BeforeEach
    void setUp() throws Exception {
        // Execute the complete dollar-quoted PostgreSQL definition as one statement.
        jdbc.execute(new ClassPathResource("db/account-procedures.sql").getContentAsString(StandardCharsets.UTF_8));
        accounts.deleteAll();
        users.deleteAll();
        String hash = passwords.hash(PASSWORD);
        alice = user("alice", hash, Role.CUSTOMER);
        bob = user("bob", hash, Role.CUSTOMER);
        admin = user("admin", hash, Role.ADMIN);
        employee = user("staff", hash, Role.EMPLOYEE);
    }

    @Test
    void closureCallsTheActualProcedureAndKeepsJointOwnershipAndHistory() throws Exception {
        long joint = banking.applyForJointAccount(alice, "bob").getId();
        banking.reviewApplication(admin, joint, true);
        mvc.perform(patch("/api/v1/accounts/{id}/close", joint).header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$", aMapWithSize(4)));
        assertEquals(AccountStatus.CLOSED, accounts.findById(joint).orElseThrow().getStatus());
        assertEquals(List.of("alice", "bob"), accounts.findOwnerUsernames(joint));
        assertEquals(1, accounts.count());
        mvc.perform(get("/api/v1/accounts").header(HttpHeaders.AUTHORIZATION, basic(bob)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("CLOSED"));
        mvc.perform(get("/api/v1/accounts/{id}/details", joint).header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        // Closure is idempotent, but approval must never reopen the record.
        mvc.perform(patch("/api/v1/accounts/{id}/close", joint).header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        mvc.perform(put("/api/v1/applications/{id}", joint).param("approve", "true")
                        .header(HttpHeaders.AUTHORIZATION, basic(employee)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void closedAccountsRejectCustomerAndAdminMoneyInBothTransferDirections() throws Exception {
        long closed = banking.applyForAccount(alice).getId();
        banking.closeAccount(admin, closed);
        long active = banking.applyForAccount(bob).getId();
        banking.reviewApplication(admin, active, true);
        banking.deposit(admin, active, new BigDecimal("20.00"));
        for (UserEntity actor : List.of(alice, admin)) {
            mvc.perform(patch("/api/v1/accounts/{id}/deposit", closed).param("amount", "1")
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
            mvc.perform(patch("/api/v1/accounts/{id}/withdraw", closed).param("amount", "1")
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
            mvc.perform(patch("/api/v1/accounts/{id}/transfer", closed)
                            .param("toAccountId", Long.toString(active)).param("amount", "1")
                            .header(HttpHeaders.AUTHORIZATION, basic(actor)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(patch("/api/v1/accounts/{id}/transfer", active)
                        .param("toAccountId", Long.toString(closed)).param("amount", "1")
                        .header(HttpHeaders.AUTHORIZATION, basic(admin)))
                .andExpect(status().isBadRequest());
        assertBalance(active, "20.00");
        assertBalance(closed, "0.00");
    }

    @Test
    void procedureProtectsBalancesAndParticipatesInTheServiceTransaction() {
        long account = banking.applyForAccount(alice).getId();
        banking.reviewApplication(admin, account, true);
        banking.deposit(admin, account, new BigDecimal("10.00"));
        assertThrows(DataAccessException.class, () -> jdbc.update("CALL close_bank_account(?)", account));
        assertEquals(AccountStatus.APPROVED, accounts.findById(account).orElseThrow().getStatus());
        assertBalance(account, "10.00");
        banking.withdraw(admin, account, new BigDecimal("10.00"));
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactions).execute(status -> {
            assertEquals(AccountStatus.CLOSED, banking.closeAccount(admin, account).getStatus());
            throw new IllegalStateException("Roll back closure and the procedure update.");
        }));
        assertEquals(AccountStatus.APPROVED, accounts.findById(account).orElseThrow().getStatus());
        assertThrows(DataAccessException.class, () -> jdbc.update("CALL close_bank_account(?)", Long.MAX_VALUE));
    }

    @Test
    void migrationIsRepeatableAndPreservesExistingBalancesAndOwnership() {
        long existing = banking.applyForAccount(alice).getId();
        banking.reviewApplication(admin, existing, true);
        banking.deposit(admin, existing, new BigDecimal("10.00"));
        jdbc.execute("ALTER TABLE bank_accounts DROP CONSTRAINT bank_accounts_status_valid");
        jdbc.execute("ALTER TABLE bank_accounts ADD CONSTRAINT bank_accounts_status_valid "
                + "CHECK (status IN ('PENDING', 'APPROVED', 'DENIED'))");
        var migration = new ResourceDatabasePopulator(new ClassPathResource("db/migrations/002_add_closed_accounts.sql"));
        migration.execute(dataSource);
        migration.execute(dataSource);
        assertBalance(existing, "10.00");
        assertEquals(List.of("alice"), accounts.findOwnerUsernames(existing));
        for (AccountStatus state : List.of(AccountStatus.PENDING, AccountStatus.APPROVED, AccountStatus.DENIED)) {
            long id = banking.applyForAccount(bob).getId();
            if (state != AccountStatus.PENDING) {
                banking.reviewApplication(admin, id, state == AccountStatus.APPROVED);
            }
            assertEquals(AccountStatus.CLOSED, banking.closeAccount(admin, id).getStatus());
        }
        long closed = accounts.findAllByStatusOrderByIdAsc(AccountStatus.CLOSED).get(0).getId();
        assertThrows(DataAccessException.class,
                () -> jdbc.update("UPDATE bank_accounts SET balance=1 WHERE id=?", closed));

        // Also upgrade databases that already used the previous status name.
        jdbc.execute("ALTER TABLE bank_accounts DROP CONSTRAINT bank_accounts_status_valid");
        jdbc.update("UPDATE bank_accounts SET status='CANCELLED' WHERE status='CLOSED'");
        jdbc.execute("ALTER TABLE bank_accounts ADD CONSTRAINT bank_accounts_status_valid "
                + "CHECK (status IN ('PENDING', 'APPROVED', 'DENIED', 'CANCELLED'))");
        migration.execute(dataSource);
        migration.execute(dataSource);
        assertEquals(AccountStatus.CLOSED, accounts.findById(closed).orElseThrow().getStatus());
        assertEquals(List.of("bob"), accounts.findOwnerUsernames(closed));
        assertBalance(existing, "10.00");
    }

    @Test
    void closedRowLockPreventsARacingDepositFromRevivingTheAccount() throws Exception {
        long id = banking.applyForAccount(alice).getId();
        banking.reviewApplication(admin, id, true);
        var executor = Executors.newFixedThreadPool(2);
        var closed = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var depositing = new CountDownLatch(1);
        try {
            var closure = executor.submit(() -> new TransactionTemplate(transactions).execute(status -> {
                banking.closeAccount(admin, id);
                closed.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for test release.");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
                return true;
            }));
            assertTrue(closed.await(10, TimeUnit.SECONDS));
            var deposit = executor.submit(() -> {
                depositing.countDown();
                try {
                    banking.deposit(admin, id, BigDecimal.ONE);
                    return true;
                } catch (ValidationException exception) {
                    return false;
                }
            });
            assertTrue(depositing.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> deposit.get(250, TimeUnit.MILLISECONDS));
            release.countDown();
            assertTrue(closure.get(10, TimeUnit.SECONDS));
            assertFalse(deposit.get(10, TimeUnit.SECONDS));
            assertEquals(AccountStatus.CLOSED, accounts.findById(id).orElseThrow().getStatus());
            assertBalance(id, "0.00");
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    private UserEntity user(String username, String hash, Role role) {
        return users.saveAndFlush(new UserEntity(0, username, hash, "Test", "User", username + "@example.com", role));
    }

    private String basic(UserEntity actor) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (actor.getUsername() + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
    }

    private void assertBalance(long id, String expected) {
        assertEquals(new BigDecimal(expected), accounts.findById(id).orElseThrow().getBalance());
    }
}
