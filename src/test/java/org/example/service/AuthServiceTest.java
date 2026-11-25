package org.example.service;

import org.example.exception.ValidationException;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.UserDao;
import org.example.util.PasswordHasher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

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
    private UserDao users;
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
        when(users.create("alice_1", HASH, "Alice", "Baker", "alice@example.com", Role.CUSTOMER))
                .thenReturn(created);

        UserEntity result = service.registerCustomer("  Alice_1  ", PASSWORD, " Alice ", " Baker ", " alice@example.com ");

        assertSame(created, result);
        verify(passwords).hash(PASSWORD);
        verify(users).create("alice_1", HASH, "Alice", "Baker", "alice@example.com", Role.CUSTOMER);
    }

    @Test
    void existingEmployeeCanCreateAnotherEmployee() {
        UserEntity created = new UserEntity(1, "employee", HASH, "Emma", "Staff", "emma@example.com", Role.EMPLOYEE);
        when(users.findByUsername("employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.create("employee", HASH, "Emma", "Staff", "emma@example.com", Role.EMPLOYEE))
                .thenReturn(created);

        assertSame(created, service.registerEmployee(existingEmployee(), "employee", PASSWORD,
                "Emma", "Staff", "emma@example.com"));

        verify(users).create("employee", HASH, "Emma", "Staff", "emma@example.com", Role.EMPLOYEE);
    }

    @Test
    void unauthenticatedUsersAndCustomersCannotCreateEmployees() {
        UserEntity unpersistedEmployee = new UserEntity(0, "employee", HASH, "Emma", "Staff",
                "emma@example.com", Role.EMPLOYEE);
        for (UserEntity actor : new UserEntity[]{null, existingCustomer(), unpersistedEmployee}) {
            assertThrows(ValidationException.class, () -> service.registerEmployee(actor,
                    "new.employee", PASSWORD, "New", "Employee", "new@example.com"));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void masterSetupCreatesNormalizedEmployeeWithHashedPassword() {
        UserEntity created = existingEmployee();
        when(users.findByUsername("master.employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.create("master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE)).thenReturn(created);

        assertSame(created, service.ensureMasterEmployee(" MASTER.EMPLOYEE ", PASSWORD));

        verify(passwords).hash(PASSWORD);
        verify(users).create("master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE);
    }

    @Test
    void repeatedMasterSetupVerifiesExistingAccountWithoutRehashingOrWriting() {
        UserEntity existing = existingEmployee();
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(existing));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);

        assertSame(existing, service.ensureMasterEmployee("master.employee", PASSWORD));
        assertSame(existing, service.ensureMasterEmployee(" MASTER.EMPLOYEE ", PASSWORD));

        verify(passwords, times(2)).verify(PASSWORD, HASH);
        verify(passwords, never()).hash(anyString());
        verify(users, never()).create(anyString(), anyString(), anyString(), anyString(), anyString(), any(Role.class));
    }

    @Test
    void masterSetupNeverPromotesAnExistingCustomer() {
        when(users.findByUsername("alice")).thenReturn(Optional.of(existingCustomer()));

        ValidationException failure = assertThrows(ValidationException.class,
                () -> service.ensureMasterEmployee("alice", PASSWORD));

        assertTrue(failure.getMessage().contains(".env"));
        assertFalse(failure.getMessage().contains(PASSWORD));
        verifyNoInteractions(passwords);
        verify(users, never()).create(anyString(), anyString(), anyString(), anyString(), anyString(), any(Role.class));
    }

    @Test
    void masterSetupRejectsAnExistingEmployeeWithoutAPersistedId() {
        UserEntity unpersisted = new UserEntity(0, "master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE);
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(unpersisted));

        assertThrows(ValidationException.class,
                () -> service.ensureMasterEmployee("master.employee", PASSWORD));

        verifyNoInteractions(passwords);
        verify(users, never()).create(anyString(), anyString(), anyString(), anyString(), anyString(), any(Role.class));
    }

    @Test
    void masterSetupRejectsPasswordMismatchWithoutResettingTheAccount() {
        when(users.findByUsername("master.employee")).thenReturn(Optional.of(existingEmployee()));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(false);

        assertThrows(ValidationException.class,
                () -> service.ensureMasterEmployee("master.employee", PASSWORD));

        verify(passwords).verify(PASSWORD, HASH);
        verify(passwords, never()).hash(anyString());
        verify(users, never()).create(anyString(), anyString(), anyString(), anyString(), anyString(), any(Role.class));
    }

    @Test
    void malformedMasterCredentialsAreRejectedBeforeDatabaseAccess() {
        for (String username : new String[]{null, "", " ", "ab", "bad user", repeat('a', 51)}) {
            assertThrows(ValidationException.class, () -> service.ensureMasterEmployee(username, PASSWORD));
        }
        for (String password : new String[]{null, "", "short", "        ", repeat('p', 129)}) {
            assertThrows(ValidationException.class,
                    () -> service.ensureMasterEmployee("master.employee", password));
        }
        verifyNoInteractions(users, passwords);
    }

    @Test
    void masterSetupReusesMatchingAccountCreatedByAnotherStartup() {
        UserEntity existing = existingEmployee();
        when(users.findByUsername("master.employee"))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(existing));
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        when(users.create("master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE))
                .thenThrow(new ValidationException("That username is already registered."));
        when(passwords.verify(PASSWORD, HASH)).thenReturn(true);

        assertSame(existing, service.ensureMasterEmployee("master.employee", PASSWORD));

        verify(users, times(1)).create("master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE);
        verify(passwords).verify(PASSWORD, HASH);
    }

    @Test
    void masterSetupPreservesCreationFailureWhenNoConcurrentAccountExists() {
        when(users.findByUsername("master.employee")).thenReturn(Optional.empty());
        when(passwords.hash(PASSWORD)).thenReturn(HASH);
        ValidationException failure = new ValidationException("Creation rejected.");
        when(users.create("master.employee", HASH, "Master", "Employee",
                "master-employee@example.invalid", Role.EMPLOYEE)).thenThrow(failure);

        assertSame(failure, assertThrows(ValidationException.class,
                () -> service.ensureMasterEmployee("master.employee", PASSWORD)));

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
        verify(users, never()).create(anyString(), anyString(), anyString(), anyString(), anyString(), any(Role.class));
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
        when(users.create(username, HASH, firstName, lastName, email, Role.CUSTOMER)).thenReturn(created);

        assertSame(created, service.registerCustomer(username, password, firstName, lastName, email));

        verify(users).create(username, HASH, firstName, lastName, email, Role.CUSTOMER);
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
        when(users.create("staff", HASH, "Emma", "Staff", "e@example.com", Role.EMPLOYEE)).thenReturn(created);

        assertSame(created, service.registerEmployee(admin, "staff", PASSWORD, "Emma", "Staff", "e@example.com"));
    }

    @Test
    void onlyPersistedAdminsCanCreateAdmins() {
        for (UserEntity actor : new UserEntity[]{null, existingCustomer(), existingEmployee(),
                new UserEntity(0, "admin", HASH, "Ada", "Admin", "a@example.com", Role.ADMIN),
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
        when(users.create("new.admin", HASH, "New", "Admin", "a@example.com", Role.ADMIN)).thenReturn(admin);

        assertSame(admin, service.registerAdmin(admin, " NEW.ADMIN ", PASSWORD, " New ", " Admin ", " a@example.com "));
        verify(users).create("new.admin", HASH, "New", "Admin", "a@example.com", Role.ADMIN);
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
