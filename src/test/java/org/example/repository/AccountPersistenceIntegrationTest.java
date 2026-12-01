package org.example.repository;

import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ValidationException;
import org.example.service.BankingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises real JPA commits, ownership mappings, row locks, and rollback without contacting RDS. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:account_jpa;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/schema.sql",
        "bank.bootstrap.enabled=false"
})
class AccountPersistenceIntegrationTest {
    @Autowired private BankAccountDao accounts;
    @Autowired private BankAccountRepository repository;
    @Autowired private UserDao users;
    @Autowired private UserRepository userRepository;
    @Autowired private BankingService banking;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    private UserEntity alice;
    private UserEntity bob;
    private UserEntity employee;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        userRepository.deleteAll();
        alice = users.create("alice", "unused-hash", "Alice", "Baker", "a@example.com", Role.CUSTOMER);
        bob = users.create("bob", "unused-hash", "Bob", "Smith", "b@example.com", Role.CUSTOMER);
        employee = users.create("staff", "unused-hash", "Emma", "Staff", "s@example.com", Role.EMPLOYEE);
    }

    @Test
    void personalAndJointApplicationsPersistAllOwnersInTheExistingTables() {
        BankAccountEntity personal = accounts.create(alice.getId());
        BankAccountEntity joint = accounts.createJoint(alice.getId(), bob.getId());

        assertEquals(AccountStatus.PENDING, personal.getStatus());
        assertEquals(new BigDecimal("0.00"), personal.getBalance());
        assertEquals(alice.getId(), joint.getUserId());
        assertEquals(List.of("alice", "bob"), accounts.findOwnerUsernames(joint.getId()));
        assertTrue(accounts.isOwner(joint.getId(), bob.getId()));
        assertFalse(accounts.isOwner(personal.getId(), bob.getId()));
        assertEquals(List.of(personal.getId(), joint.getId()),
                accounts.findByUserId(alice.getId()).stream().map(BankAccountEntity::getId).toList());
        assertEquals(List.of(joint.getId()),
                accounts.findByUserId(bob.getId()).stream().map(BankAccountEntity::getId).toList());
        assertEquals(2, accounts.findPending().size());
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM bank_account_owners", Integer.class));
    }

    @Test
    void invalidOwnersLeaveNoAccountOrOwnershipRecords() {
        assertThrows(ValidationException.class, () -> accounts.create(employee.getId()));
        assertThrows(ValidationException.class, () -> accounts.create(Long.MAX_VALUE));
        assertThrows(ValidationException.class, () -> accounts.createJoint(alice.getId(), alice.getId()));
        assertThrows(ValidationException.class, () -> accounts.createJoint(alice.getId(), employee.getId()));
        assertThrows(ValidationException.class, () -> accounts.createJoint(alice.getId(), Long.MAX_VALUE));
        assertEquals(0, repository.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM bank_account_owners", Integer.class));
    }

    @Test
    void decisionsPersistAndCannotBeAppliedTwice() {
        BankAccountEntity approved = accounts.create(alice.getId());
        BankAccountEntity denied = accounts.create(bob.getId());
        accounts.updateStatus(approved.getId(), AccountStatus.APPROVED);
        accounts.updateStatus(denied.getId(), AccountStatus.DENIED);

        assertEquals(AccountStatus.APPROVED, accounts.findById(approved.getId()).orElseThrow().getStatus());
        assertEquals(AccountStatus.DENIED, accounts.findById(denied.getId()).orElseThrow().getStatus());
        assertTrue(accounts.findPending().isEmpty());
        assertThrows(ValidationException.class, () -> accounts.updateStatus(approved.getId(), AccountStatus.DENIED));
        assertThrows(ValidationException.class, () -> accounts.updateStatus(denied.getId(), AccountStatus.APPROVED));
        assertThrows(ValidationException.class, () -> accounts.updateStatus(approved.getId(), AccountStatus.PENDING));
        assertThrows(ValidationException.class, () -> accounts.updateStatus(Long.MAX_VALUE, AccountStatus.APPROVED));
    }

    @Test
    void jointOwnersUseTheSpringManagedBankingServiceWithExistingPermissionChecks() {
        BankAccountEntity joint = banking.applyForJointAccount(alice, " BOB ");
        banking.reviewApplication(employee, joint.getId(), true);
        banking.deposit(bob, joint.getId(), new BigDecimal("50.00"));
        banking.withdraw(alice, joint.getId(), new BigDecimal("10.00"));
        assertBalance(joint.getId(), "40.00");
        assertEquals(List.of("alice", "bob"), banking.getAccountOwnerUsernames(employee, joint.getId()));
        assertEquals(joint.getId(), banking.getCustomerAccounts(employee, bob.getId()).get(0).getId());

        BankAccountEntity personal = banking.applyForAccount(alice);
        banking.reviewApplication(employee, personal.getId(), true);
        assertThrows(ValidationException.class, () -> banking.deposit(bob, personal.getId(), BigDecimal.ONE));
        banking.transfer(bob, joint.getId(), personal.getId(), new BigDecimal("5.00"));
        assertBalance(joint.getId(), "35.00");
        assertBalance(personal.getId(), "5.00");
    }

    @Test
    void invalidMoneyOperationsDoNotChangePersistedBalances() {
        long id = approvedAccount(alice, "100.00");
        for (BigDecimal amount : new BigDecimal[]{null, BigDecimal.ZERO, new BigDecimal("-1"),
                new BigDecimal("1.001"), new BigDecimal("100000000000000000.00")}) {
            assertThrows(ValidationException.class, () -> accounts.deposit(id, amount));
            assertThrows(ValidationException.class, () -> accounts.withdraw(id, amount));
        }
        assertThrows(ValidationException.class, () -> accounts.withdraw(id, new BigDecimal("100.01")));
        assertBalance(id, "100.00");
        accounts.withdraw(id, new BigDecimal("100.00"));
        assertBalance(id, "0.00");

        long pending = accounts.create(bob.getId()).getId();
        assertThrows(ValidationException.class, () -> accounts.deposit(pending, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> accounts.withdraw(pending, BigDecimal.ONE));
        long full = approvedAccount(bob, "99999999999999999.99");
        assertThrows(ValidationException.class, () -> accounts.deposit(full, new BigDecimal("0.01")));
        assertBalance(full, "99999999999999999.99");
    }

    @Test
    void rejectedTransfersPreserveBothBalances() {
        long source = approvedAccount(alice, "100.00");
        long destination = approvedAccount(bob, "99999999999999999.99");
        assertThrows(ValidationException.class, () -> accounts.transfer(source, source, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> accounts.transfer(source, destination, new BigDecimal("101")));
        assertThrows(ValidationException.class, () -> accounts.transfer(source, destination, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> accounts.transfer(source, Long.MAX_VALUE, BigDecimal.ONE));
        long pending = accounts.create(bob.getId()).getId();
        assertThrows(ValidationException.class, () -> accounts.transfer(source, pending, BigDecimal.ONE));
        assertBalance(source, "100.00");
        assertBalance(destination, "99999999999999999.99");
    }

    @Test
    void failedDestinationWriteRollsBackTheSourceDebit() {
        long source = approvedAccount(alice, "100.00");
        long destination = approvedAccount(bob, "20.00");
        jdbc.execute("ALTER TABLE bank_accounts ADD CONSTRAINT test_reject_destination "
                + "CHECK (id <> " + destination + " OR balance <= 20.00)");
        try {
            assertThrows(RuntimeException.class,
                    () -> accounts.transfer(source, destination, new BigDecimal("10.00")));
            assertBalance(source, "100.00");
            assertBalance(destination, "20.00");
        } finally {
            jdbc.execute("ALTER TABLE bank_accounts DROP CONSTRAINT test_reject_destination");
        }
    }

    @Test
    void serviceTransferParticipatesInTheCallersTransaction() {
        long source = approvedAccount(alice, "100.00");
        long destination = approvedAccount(bob, "20.00");
        assertThrows(IllegalStateException.class, () -> new TransactionTemplate(transactionManager).execute(status -> {
            banking.transfer(alice, source, destination, new BigDecimal("10.00"));
            repository.flush();
            throw new IllegalStateException("Simulate a later failure in the same transaction.");
        }));
        assertBalance(source, "100.00");
        assertBalance(destination, "20.00");
    }

    @Test
    void concurrentWithdrawalsCannotOverdrawAnAccount() throws Exception {
        long id = approvedAccount(alice, "100.00");
        Callable<Boolean> withdraw = () -> {
            try {
                accounts.withdraw(id, new BigDecimal("80.00"));
                return true;
            } catch (ValidationException exception) {
                return false;
            }
        };
        List<Boolean> results = concurrently(withdraw, withdraw);
        assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
        assertBalance(id, "20.00");
    }

    @Test
    void oppositeTransfersCompleteWithoutDeadlockOrLostMoney() throws Exception {
        long first = approvedAccount(alice, "100.00");
        long second = approvedAccount(bob, "100.00");
        concurrently(() -> {
            accounts.transfer(first, second, new BigDecimal("10.00"));
            return true;
        }, () -> {
            accounts.transfer(second, first, new BigDecimal("10.00"));
            return true;
        });
        assertBalance(first, "100.00");
        assertBalance(second, "100.00");
    }

    @Test
    void lockedWriteRefreshesAnEntityReadBeforeAnotherTransactionCommitted() {
        long id = approvedAccount(alice, "100.00");
        assertThrows(ValidationException.class, () -> new TransactionTemplate(transactionManager).execute(status -> {
            assertEquals(new BigDecimal("100.00"), accounts.findById(id).orElseThrow().getBalance());
            CompletableFuture.runAsync(() -> accounts.withdraw(id, new BigDecimal("80.00")))
                    .orTimeout(10, TimeUnit.SECONDS).join();
            banking.withdraw(alice, id, new BigDecimal("80.00"));
            return null;
        }));
        assertBalance(id, "20.00");
    }

    private long approvedAccount(UserEntity owner, String balance) {
        long id = accounts.create(owner.getId()).getId();
        accounts.updateStatus(id, AccountStatus.APPROVED);
        accounts.deposit(id, new BigDecimal(balance));
        return id;
    }

    private void assertBalance(long id, String expected) {
        assertEquals(new BigDecimal(expected), accounts.findById(id).orElseThrow().getBalance());
    }

    private <T> List<T> concurrently(Callable<T> first, Callable<T> second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var ready = new CyclicBarrier(2);
        try {
            var one = executor.submit(() -> {
                ready.await(10, TimeUnit.SECONDS);
                return first.call();
            });
            var two = executor.submit(() -> {
                ready.await(10, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }
}
