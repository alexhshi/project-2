package org.example.service;

import org.example.exception.ValidationException;
import org.example.exception.DuplicateUsernameException;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.UserRepository;
import org.example.util.PasswordHasher;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tests registration validation, password handling, login, and employee/admin provisioning with mocked dependencies. */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    private static final String PASSWORD = "good-password1";
    private static final String HASH = "stored-password-hash";

    @Mock
    private UserRepository users;
    @Mock
    private PasswordHasher passwords;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, passwords);
    }

    @Test
    void registrationNormalizesFieldsAndHashesPassword() {
        UserEntity created = new UserEntity(1, "alice_1", HASH, "Alice", "Baker", "alice@example.com", Role.CUSTOMER);
        when(users.findByUsername("alice_1")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(created);

        UserEntity result = service.registerCustomer("  Alice_1  ", PASSWORD, " Alice ", " Baker ", " alice@example.com ");

        assertSame(created, result);
        verify(passwords).hash(PASSWORD);
        verifySavedUser("alice_1", HASH, "Alice", "Baker", "alice@example.com", Role.CUSTOMER);
    }

    private void verifySavedUser(String username, String hash, String firstName, String lastName,
                                 String email, Role role) {
        ArgumentCaptor<UserEntity> saved = ArgumentCaptor.forClass(UserEntity.class);
        verify(users).saveAndFlush(saved.capture());
        UserEntity user = saved.getValue();
        assertAll(
                () -> assertEquals(username, user.getUsername()),
                () -> assertEquals(hash, user.getPasswordHash()),
                () -> assertEquals(firstName, user.getFirstName()),
                () -> assertEquals(lastName, user.getLastName()),
                () -> assertEquals(email, user.getEmail()),
                () -> assertEquals(role, user.getRole()));
    }

    @Test
    void databaseDuplicateUsernameIsTranslatedByTheService() {
        when(users.findByUsername("alice")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenThrow(new DataIntegrityViolationException(
                "Duplicate username", new SQLException("Duplicate", "23505")));

        assertThrows(DuplicateUsernameException.class,
                () -> service.registerCustomer("alice", PASSWORD, "Alice", "Baker", "a@example.com"));
    }

    @Test
    void bootstrapDuplicateFailureIsPreservedWhenNoMatchingAccountCanBeReloaded() {
        when(users.findByUsername("master.employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenThrow(new DataIntegrityViolationException(
                "Duplicate username", new SQLException("Duplicate", "23505")));

        assertThrows(DuplicateUsernameException.class,
                () -> service.ensureMasterAdmin("master.employee", PASSWORD));
        verify(passwords, never()).verify(anyString(), anyString());
    }

    @Test
    void unrelatedPersistenceFailuresAreNotReportedAsDuplicateUsernames() {
        when(users.findByUsername("alice")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        for (DataIntegrityViolationException failure : new DataIntegrityViolationException[]{
                new DataIntegrityViolationException("Check constraint", new SQLException("Check", "23514")),
                new DataIntegrityViolationException("Other integrity failure")}) {
            doThrow(failure).when(users).saveAndFlush(any(UserEntity.class));
            assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                    () -> service.registerCustomer("alice", PASSWORD, "Alice", "Baker", "a@example.com")));
        }
    }

    @Test
    void existingEmployeeCanCreateAnotherEmployee() {
        UserEntity created = new UserEntity(1, "employee", HASH, "Emma", "Staff", "emma@example.com", Role.EMPLOYEE);
        when(users.findByUsername("employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(created);

        assertSame(created, service.registerEmployee(existingEmployee(), "employee", PASSWORD,
                "Emma", "Staff", "emma@example.com"));

        verifySavedUser("employee", HASH, "Emma", "Staff", "emma@example.com", Role.EMPLOYEE);
    }

    @Test
    void unauthenticatedUsersAndCustomersCannotCreateEmployees() {
        for (UserEntity actor : new UserEntity[]{null, existingCustomer()}) {
            assertThrows(ValidationException.class, () -> service.registerEmployee(actor,
                    "new.employee", PASSWORD, "New", "Employee", "new@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void unsavedEmployeeAndAdminActorsAreInvalidApplicationState() {
        UserEntity employee = new UserEntity(0, "employee", HASH, "Emma", "Staff",
                "emma@example.com", Role.EMPLOYEE);
        UserEntity admin = new UserEntity(0, "admin", HASH, "Ada", "Admin",
                "admin@example.com", Role.ADMIN);

        IllegalStateException employeeFailure = assertThrows(IllegalStateException.class,
                () -> service.registerEmployee(employee, "new.employee", PASSWORD,
                        "New", "Employee", "new@example.com"));
        IllegalStateException adminFailure = assertThrows(IllegalStateException.class,
                () -> service.registerAdmin(admin, "new.admin", PASSWORD,
                        "New", "Admin", "new@example.com"));

        assertTrue(employeeFailure.getMessage().contains("database ID"));
        assertTrue(adminFailure.getMessage().contains("database ID"));
        assertFalse(employeeFailure.getMessage().contains(PASSWORD));
        assertFalse(adminFailure.getMessage().contains(PASSWORD));
        verifyNoInteractions(users, passwords);
    }

    @Test
    void masterSetupCreatesNormalizedAdminWithHashedPassword() {
        UserEntity created = existingMasterAdmin();
        when(users.findByUsername("master.employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(created);

        assertSame(created, service.ensureMasterAdmin(" MASTER.EMPLOYEE ", PASSWORD));

        verify(passwords).hash(PASSWORD);
        verifySavedUser("master.employee", HASH, "Master", "Admin",
                "master-admin@example.invalid", Role.ADMIN);
    }

    @Test
    void repeatedMasterSetupVerifiesExistingAccountWithoutRehashingOrWriting() {
        UserEntity existing = existingMasterAdmin();
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(existing));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);

        assertSame(existing, service.ensureMasterAdmin("master.employee", PASSWORD));
        assertSame(existing, service.ensureMasterAdmin(" MASTER.EMPLOYEE ", PASSWORD));

        verify(passwords, times(2)).verify(PASSWORD, HASH);
        verify(passwords, never()).hash(anyString());
        verify(users, never()).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void masterSetupNeverPromotesAnExistingCustomer() {
        when(users.findByUsername("alice")).thenReturn(Optional.of(existingCustomer()));

        ValidationException failure = assertThrows(ValidationException.class,
                () -> service.ensureMasterAdmin("alice", PASSWORD));

        assertTrue(failure.getMessage().contains(".env"));
        assertFalse(failure.getMessage().contains(PASSWORD));
        verifyNoInteractions(passwords);
        verify(users, never()).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void masterSetupRejectsExistingEmployeesAndMissingRolesWithoutPromotingThem() {
        for (Role role : new Role[]{Role.EMPLOYEE, null}) {
            UserEntity existing = new UserEntity(10, "master.employee", HASH, "Master", "Employee",
                    "master-employee@example.invalid", role);
            when(users.findByUsername("master.employee")).thenReturn(Optional.of(existing));

            assertThrows(ValidationException.class, () -> service.ensureMasterAdmin("master.employee", PASSWORD));
            assertEquals(role, existing.getRole());
        }
        verifyNoInteractions(passwords);
        verify(users, never()).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void masterSetupRejectsAnExistingAdminWithoutAPersistedId() {
        UserEntity unpersisted = new UserEntity(0, "master.employee", HASH, "Master", "Admin",
                "master-admin@example.invalid", Role.ADMIN);
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(unpersisted));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> service.ensureMasterAdmin("master.employee", PASSWORD));

        assertTrue(failure.getMessage().contains("database ID"));
        verifyNoInteractions(passwords);
        verify(users, never()).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void masterSetupRejectsPasswordMismatchWithoutResettingTheAccount() {
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(existingMasterAdmin()));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(false);

        assertThrows(ValidationException.class,
                () -> service.ensureMasterAdmin("master.employee", PASSWORD));

        verify(passwords).verify(PASSWORD, HASH);
        verify(passwords, never()).hash(anyString());
        verify(users, never()).saveAndFlush(any(UserEntity.class));
    }

    @Test
    void malformedMasterCredentialsAreRejectedBeforeDatabaseAccess() {
        for (String username : new String[]{null, "", " ", "ab", "bad user", repeat('a', 51)}) {
            assertThrows(ValidationException.class, () -> service.ensureMasterAdmin(username, PASSWORD));
        }
        for (String password : new String[]{null, "", "short", "        ", repeat('p', 129)}) {
            assertThrows(ValidationException.class,
                    () -> service.ensureMasterAdmin("master.employee", password));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void masterSetupReusesMatchingAccountCreatedByAnotherStartup() {
        UserEntity existing = existingMasterAdmin();
        when(users.findByUsername("master.employee"))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(existing));
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenThrow(new DataIntegrityViolationException("Duplicate username", new SQLException("Duplicate", "23505")));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);

        assertSame(existing, service.ensureMasterAdmin("master.employee", PASSWORD));

        verifySavedUser("master.employee", HASH, "Master", "Admin",
                "master-admin@example.invalid", Role.ADMIN);
        verify(passwords).verify(PASSWORD, HASH);
    }

    @Test
    void masterSetupPreservesCreationFailureWhenNoConcurrentAccountExists() {
        when(users.findByUsername("master.employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        ValidationException failure = new ValidationException("Creation rejected.");
        when(users.saveAndFlush(any(UserEntity.class))).thenThrow(failure);

        assertSame(failure, assertThrows(ValidationException.class,
                () -> service.ensureMasterAdmin("master.employee", PASSWORD)));

        verify(passwords, never()).verify(anyString(), anyString());
    }

    @Test
    void loginAcceptsNormalizedUsernameAndCorrectPassword() {
        UserEntity existing = existingCustomer();
        when(users.findByUsername("alice")).thenReturn(Optional.of(existing));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);

        assertSame(existing, service.login(" ALICE ", PASSWORD));

        verify(users).findByUsername("alice");
        verify(passwords).verify(PASSWORD, HASH);
    }

    @Test
    void duplicateUsernameIsRejectedIgnoringCaseAndWhitespace() {
        when(users.findByUsername("alice")).thenReturn(Optional.of(existingCustomer()));

        assertThrows(ValidationException.class,
                () -> service.registerCustomer(" ALICE ", PASSWORD, "Alice", "Baker", "a@example.com"));

        verify(users).findByUsername("alice");
        verify(users, never()).saveAndFlush(any(UserEntity.class));
        verifyNoInteractions(passwords);
    }

    @Test
    void invalidUsernamesAreRejectedBeforeAccessingTheDatabase() {
        String[] invalid = {null, "", "  ", "ab", repeat('a', 51), "a b", "abc!"};
        for (String username : invalid) {
            assertThrows(ValidationException.class,
                    () -> service.registerCustomer(username, PASSWORD, "Alice", "Baker", "a@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void invalidPasswordsAreRejectedBeforeAccessingTheDatabase() {
        String[] invalid = {null, "", "1234567", "        ", repeat('a', 129)};
        for (String password : invalid) {
            assertThrows(ValidationException.class,
                    () -> service.registerCustomer("alice", password, "Alice", "Baker", "a@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void missingOrLongFirstNameIsRejected() {
        for (String name : new String[]{null, "", "   ", repeat('a', 101)}) {
            assertThrows(ValidationException.class,
                    () -> service.registerCustomer("alice", PASSWORD, name, "Baker", "a@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void missingOrLongLastNameIsRejected() {
        for (String name : new String[]{null, "", "   ", repeat('a', 101)}) {
            assertThrows(ValidationException.class,
                    () -> service.registerCustomer("alice", PASSWORD, "Alice", name, "a@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void invalidEmailIsRejected() {
        String[] invalid = {null, "", "   ", "not-an-email", "a@@example.com", "a b@example.com", repeat('a', 255)};
        for (String email : invalid) {
            assertThrows(ValidationException.class,
                    () -> service.registerCustomer("alice", PASSWORD, "Alice", "Baker", email));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void registrationAcceptsMaximumLengths() {
        String username = repeat('a', 50);
        String password = repeat('p', 128);
        String firstName = repeat('a', 100);
        String lastName = repeat('b', 100);
        String email = repeat('a', 242) + "@example.com";
        UserEntity created = new UserEntity(1, username, HASH, firstName, lastName, email, Role.CUSTOMER);
        when(users.findByUsername(username)).thenReturn(Optional.empty());
        when(passwords.hash(password)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(created);

        assertSame(created, service.registerCustomer(username, password, firstName, lastName, email));

        verifySavedUser(username, HASH, firstName, lastName, email, Role.CUSTOMER);
    }

    @Test
    void badCredentialsShareOneMessage() {
        when(users.findByUsername("unknown")).thenReturn(Optional.empty());
        when(users.findByUsername("alice")).thenReturn(Optional.of(existingCustomer()));
        when(passwords.verify("wrong-password", HASH)).thenReturn(false);

        String unknown = assertThrows(ValidationException.class,
                () -> service.login("unknown", PASSWORD)).getMessage();
        String wrong = assertThrows(ValidationException.class,
                () -> service.login("alice", "wrong-password")).getMessage();

        assertEquals("Invalid username or password.", unknown);
        assertEquals(unknown, wrong);
        verify(passwords, never()).verify(eq(PASSWORD), anyString());
        verify(passwords).verify("wrong-password", HASH);
    }

    @Test
    void malformedLoginInputsAreRejectedBeforeDatabaseOrPasswordChecks() {
        for (String username : new String[]{null, "", " ", repeat('u', 51)}) {
            assertThrows(ValidationException.class, () -> service.login(username, PASSWORD));
        }
        for (String password : new String[]{null, "", repeat('p', 129)}) {
            assertThrows(ValidationException.class, () -> service.login("alice", password));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void adminCanCreateEmployeeWithExistingRegistrationRules() {
        UserEntity admin = new UserEntity(20, "admin", HASH, "Ada", "Admin", "admin@example.com", Role.ADMIN);
        UserEntity created = existingEmployee();
        when(users.findByUsername("staff")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(created);

        assertSame(created, service.registerEmployee(admin, "staff", PASSWORD, "Emma", "Staff", "e@example.com"));
    }

    @Test
    void onlyPersistedAdminsCanCreateAdmins() {
        for (UserEntity actor : new UserEntity[]{null, existingCustomer(), existingEmployee(),
                new UserEntity(10, "no-role", HASH, "A", "B", "a@example.com", null)}) {
            assertThrows(ValidationException.class, () -> service.registerAdmin(actor, "new.admin", PASSWORD,
                    "New", "Admin", "a@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void adminProvisioningHashesPasswordsAndNormalizesFields() {
        UserEntity admin = new UserEntity(20, "admin", HASH, "Ada", "Admin", "admin@example.com", Role.ADMIN);
        when(users.findByUsername("new.admin")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.saveAndFlush(any(UserEntity.class))).thenReturn(admin);

        assertSame(admin, service.registerAdmin(admin, " NEW.ADMIN ", PASSWORD, " New ", " Admin ", " a@example.com "));
        verifySavedUser("new.admin", HASH, "New", "Admin", "a@example.com", Role.ADMIN);
    }

    @Test
    void adminLoginUsesTheSameStoredPasswordVerification() {
        UserEntity admin = new UserEntity(20, "admin", HASH, "Ada", "Admin", "admin@example.com", Role.ADMIN);
        when(users.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);
        assertSame(admin, service.login(" ADMIN ", PASSWORD));
    }

    @Test
    void missingRoleCannotProvisionEmployees() {
        UserEntity actor = new UserEntity(10, "no-role", HASH, "A", "B", "a@example.com", null);
        assertThrows(ValidationException.class, () -> service.registerEmployee(actor, "staff", PASSWORD,
                "Emma", "Staff", "e@example.com"));
        verifyNoInteractions(users, passwords);
    }

    private UserEntity existingCustomer() {
        return new UserEntity(1, "alice", HASH, "Alice", "Baker", "alice@example.com", Role.CUSTOMER);
    }

    private UserEntity existingMasterAdmin() {
        return new UserEntity(10, "master.employee", HASH, "Master", "Admin",
                "master-admin@example.invalid", Role.ADMIN);
    }

    private UserEntity existingEmployee() {
        return new UserEntity(10, "master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE);
    }

    private static String repeat(char letter, int count) {
        StringBuilder result = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            result.append(letter);
        }
        return result.toString();
    }
}
