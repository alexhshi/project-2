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
    @Autowired private BankAccountRepository repository;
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
        alice = createUser("alice", "unused-hash", "Alice", "Baker", "a@example.com", Role.CUSTOMER);
        bob = createUser("bob", "unused-hash", "Bob", "Smith", "b@example.com", Role.CUSTOMER);
        employee = createUser("staff", "unused-hash", "Emma", "Staff", "s@example.com", Role.EMPLOYEE);
    }

    @Test
    void personalAndJointApplicationsPersistAllOwnersInTheExistingTables() {
        BankAccountEntity personal = banking.applyForAccount(alice);
        BankAccountEntity joint = banking.applyForJointAccount(alice, bob.getUsername());

        assertEquals(AccountStatus.PENDING, personal.getStatus());
        assertEquals(new BigDecimal("0.00"), personal.getBalance());
        assertEquals(alice.getId(), joint.getUserId());
        assertEquals(List.of("alice", "bob"), repository.findOwnerUsernames(joint.getId()));
        assertTrue(repository.isOwner(joint.getId(), bob.getId()));
        assertFalse(repository.isOwner(personal.getId(), bob.getId()));
        assertEquals(List.of(personal.getId(), joint.getId()),
                repository.findOwnedByUserId(alice.getId()).stream().map(BankAccountEntity::getId).toList());
        assertEquals(List.of(joint.getId()),
                repository.findOwnedByUserId(bob.getId()).stream().map(BankAccountEntity::getId).toList());
        assertEquals(2, repository.findAllByStatusOrderByIdAsc(AccountStatus.PENDING).size());
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM bank_account_owners", Integer.class));
    }

    @Test
    void invalidOwnersLeaveNoAccountOrOwnershipRecords() {
        UserEntity missing = new UserEntity(Long.MAX_VALUE, "missing", "unused-hash", "A", "B",
                "missing@example.com", Role.CUSTOMER);
        assertThrows(ValidationException.class, () -> banking.applyForAccount(employee));
        assertThrows(ValidationException.class, () -> banking.applyForAccount(missing));
        assertThrows(ValidationException.class, () -> banking.applyForJointAccount(alice, alice.getUsername()));
        assertThrows(ValidationException.class, () -> banking.applyForJointAccount(alice, employee.getUsername()));
        assertThrows(ValidationException.class, () -> banking.applyForJointAccount(alice, "missing"));
        assertEquals(0, repository.count());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM bank_account_owners", Integer.class));
    }

    @Test
    void decisionsPersistAndCannotBeAppliedTwice() {
        BankAccountEntity approved = banking.applyForAccount(alice);
        BankAccountEntity denied = banking.applyForAccount(bob);
        banking.reviewApplication(employee, approved.getId(), true);
        banking.reviewApplication(employee, denied.getId(), false);

        assertEquals(AccountStatus.APPROVED, repository.findById(approved.getId()).orElseThrow().getStatus());
        assertEquals(AccountStatus.DENIED, repository.findById(denied.getId()).orElseThrow().getStatus());
        assertTrue(repository.findAllByStatusOrderByIdAsc(AccountStatus.PENDING).isEmpty());
        assertThrows(ValidationException.class, () -> banking.reviewApplication(employee, approved.getId(), false));
        assertThrows(ValidationException.class, () -> banking.reviewApplication(employee, denied.getId(), true));
        assertThrows(ValidationException.class, () -> banking.reviewApplication(employee, Long.MAX_VALUE, true));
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
            assertThrows(ValidationException.class, () -> banking.deposit(alice, id, amount));
            assertThrows(ValidationException.class, () -> banking.withdraw(alice, id, amount));
        }
        assertThrows(ValidationException.class, () -> banking.withdraw(alice, id, new BigDecimal("100.01")));
        assertBalance(id, "100.00");
        banking.withdraw(alice, id, new BigDecimal("100.00"));
        assertBalance(id, "0.00");

        long pending = banking.applyForAccount(bob).getId();
        assertThrows(ValidationException.class, () -> banking.deposit(bob, pending, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> banking.withdraw(bob, pending, BigDecimal.ONE));
        long full = approvedAccount(bob, "99999999999999999.99");
        assertThrows(ValidationException.class, () -> banking.deposit(bob, full, new BigDecimal("0.01")));
        assertBalance(full, "99999999999999999.99");
    }

    @Test
    void rejectedTransfersPreserveBothBalances() {
        long source = approvedAccount(alice, "100.00");
        long destination = approvedAccount(bob, "99999999999999999.99");
        assertThrows(ValidationException.class, () -> banking.transfer(alice, source, source, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> banking.transfer(alice, source, destination, new BigDecimal("101")));
        assertThrows(ValidationException.class, () -> banking.transfer(alice, source, destination, BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> banking.transfer(alice, source, Long.MAX_VALUE, BigDecimal.ONE));
        long pending = banking.applyForAccount(bob).getId();
        assertThrows(ValidationException.class, () -> banking.transfer(alice, source, pending, BigDecimal.ONE));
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
                    () -> banking.transfer(alice, source, destination, new BigDecimal("10.00")));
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
                banking.withdraw(alice, id, new BigDecimal("80.00"));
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
            banking.transfer(alice, first, second, new BigDecimal("10.00"));
            return true;
        }, () -> {
            banking.transfer(bob, second, first, new BigDecimal("10.00"));
            return true;
        });
        assertBalance(first, "100.00");
        assertBalance(second, "100.00");
    }

    @Test
    void lockedWriteRefreshesAnEntityReadBeforeAnotherTransactionCommitted() {
        long id = approvedAccount(alice, "100.00");
        assertThrows(ValidationException.class, () -> new TransactionTemplate(transactionManager).execute(status -> {
            assertEquals(new BigDecimal("100.00"), repository.findById(id).orElseThrow().getBalance());
            CompletableFuture.runAsync(() -> banking.withdraw(alice, id, new BigDecimal("80.00")))
                    .orTimeout(10, TimeUnit.SECONDS).join();
            banking.withdraw(alice, id, new BigDecimal("80.00"));
            return null;
        }));
        assertBalance(id, "20.00");
    }

    private UserEntity createUser(String username, String hash, String firstName, String lastName,
                                  String email, Role role) {
        return userRepository.saveAndFlush(new UserEntity(0, username, hash, firstName, lastName, email, role));
    }

    private long approvedAccount(UserEntity owner, String balance) {
        long id = banking.applyForAccount(owner).getId();
        banking.reviewApplication(employee, id, true);
        banking.deposit(owner, id, new BigDecimal(balance));
        return id;
    }

    private void assertBalance(long id, String expected) {
        assertEquals(new BigDecimal(expected), repository.findById(id).orElseThrow().getBalance());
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
