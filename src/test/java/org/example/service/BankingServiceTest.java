package org.example.service;

import jakarta.persistence.EntityManager;
import org.mockito.ArgumentCaptor;
import org.example.exception.ValidationException;
import org.example.exception.ForbiddenException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountRepository;
import org.example.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tests account ownership, role checks, application decisions, and money rules with mocked repositories. */
@ExtendWith(MockitoExtension.class)
class BankingServiceTest {
    @Mock
    private UserRepository users;
    @Mock
    private BankAccountRepository accounts;

    @Mock
    private EntityManager entityManager;
    private final Map<BankAccountEntity, BigDecimal> originalBalances = new IdentityHashMap<>();
    private final Map<BankAccountEntity, AccountStatus> originalStatuses = new IdentityHashMap<>();

    private BankingService service;
    private UserEntity customer;
    private UserEntity otherCustomer;
    private UserEntity employee;
    private BankAccountEntity checking;
    private BankAccountEntity recipient;

    @BeforeEach
    void setUp() {
        service = new BankingService(users, accounts, entityManager);
        customer = new UserEntity(1, "alice", "hash", "Alice", "Baker", "a@example.com", Role.CUSTOMER);
        otherCustomer = new UserEntity(2, "bob", "hash", "Bob", "Smith", "b@example.com", Role.CUSTOMER);
        employee = new UserEntity(3, "staff", "hash", "Emma", "Staff", "e@example.com", Role.EMPLOYEE);
        checking = new BankAccountEntity(10, customer.getId(), new BigDecimal("100.00"), AccountStatus.APPROVED);
        recipient = new BankAccountEntity(20, otherCustomer.getId(), new BigDecimal("20.00"), AccountStatus.APPROVED);
        lenient().when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        lenient().when(users.findById(otherCustomer.getId())).thenReturn(Optional.of(otherCustomer));
    }

    @Test
    void applicationIsCreatedForTheLoggedInCustomer() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        when(accounts.saveAndFlush(any(BankAccountEntity.class))).thenReturn(pending);

        assertSame(pending, service.applyForAccount(customer));

        ArgumentCaptor<BankAccountEntity> saved = ArgumentCaptor.forClass(BankAccountEntity.class);
        verify(accounts).saveAndFlush(saved.capture());
        assertEquals(customer.getId(), saved.getValue().getUserId());
        assertEquals(AccountStatus.PENDING, saved.getValue().getStatus());
        assertEquals(new BigDecimal("0.00"), saved.getValue().getBalance());
        verify(users).findById(customer.getId());
    }

    @Test
    void customerAccountsAreLookedUpUsingTheLoggedInCustomerId() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        List<BankAccountEntity> owned = Arrays.asList(checking, pending);
        when(accounts.findOwnedByUserId(customer.getId())).thenReturn(owned);

        assertSame(owned, service.getMyAccounts(customer));

        verify(accounts).findOwnedByUserId(customer.getId());
        verify(accounts, never()).findOwnedByUserId(otherCustomer.getId());
    }

    @Test
    void depositAddsTheExactAmountToTheLockedAccount() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        assertSame(checking, service.deposit(customer, checking.getId(), new BigDecimal("10.25")));
        assertEquals(new BigDecimal("110.25"), checking.getBalance());
        verify(accounts).findLockedById(checking.getId());
    }

    @Test
    void wholeDollarAmountIsNormalizedToCents() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        service.deposit(customer, checking.getId(), BigDecimal.ONE);
        assertEquals(new BigDecimal("101.00"), checking.getBalance());
    }

    @Test
    void withdrawalCanEmptyAnAccount() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        assertSame(checking, service.withdraw(customer, checking.getId(), new BigDecimal("100.00")));
        assertEquals(new BigDecimal("0.00"), checking.getBalance());
    }

    @Test
    void transferToAnotherCustomerLocksBothAccountsAndUpdatesBothBalances() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        givenAccount(recipient);
        service.transfer(customer, checking.getId(), recipient.getId(), new BigDecimal("35.75"));
        assertEquals(new BigDecimal("64.25"), checking.getBalance());
        assertEquals(new BigDecimal("55.75"), recipient.getBalance());
        var locks = inOrder(accounts);
        locks.verify(accounts).findLockedById(checking.getId());
        locks.verify(accounts).findLockedById(recipient.getId());
    }

    @Test
    void transferCanSendBetweenOwnAccountsAndNormalizesTheAmount() {
        BankAccountEntity savings = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.APPROVED);
        givenAccount(checking);
        givenAccount(savings);
        givenOwnership(checking, customer);

        service.transfer(customer, checking.getId(), savings.getId(), new BigDecimal("100"));

        assertEquals(new BigDecimal("0.00"), checking.getBalance());
        assertEquals(new BigDecimal("100.00"), savings.getBalance());
    }

    @Test
    void invalidAmountsCannotReadOrMutateAccounts() {
        BigDecimal[] invalid = {null, BigDecimal.ZERO, new BigDecimal("-1.00"),
                new BigDecimal("0.001"), new BigDecimal("100000000000000000.00")};
        for (BigDecimal amount : invalid) {
            assertThrows(ValidationException.class, () -> service.deposit(customer, checking.getId(), amount));
            assertThrows(ValidationException.class, () -> service.withdraw(customer, checking.getId(), amount));
            assertThrows(ValidationException.class,
                    () -> service.transfer(customer, checking.getId(), recipient.getId(), amount));
        }
        verifyNoInteractions(users, accounts);
    }

    @Test
    void depositCannotOverflowDatabasePrecision() {
        BankAccountEntity rich = new BankAccountEntity(30, customer.getId(), new BigDecimal("99999999999999999.99"), AccountStatus.APPROVED);
        givenAccount(rich);
        givenOwnership(rich, customer);

        assertThrows(ValidationException.class,
                () -> service.deposit(customer, rich.getId(), new BigDecimal("0.01")));

        verifyNoAccountChanges();
    }

    @Test
    void exactMaximumBalanceIsAccepted() {
        BankAccountEntity empty = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.APPROVED);
        givenAccount(empty);
        givenOwnership(empty, customer);
        assertSame(empty, service.deposit(customer, empty.getId(), new BigDecimal("99999999999999999.99")));
        assertEquals(new BigDecimal("99999999999999999.99"), empty.getBalance());
    }

    @Test
    void transferCannotOverflowRecipientBalance() {
        BankAccountEntity rich = new BankAccountEntity(30, otherCustomer.getId(), new BigDecimal("99999999999999999.99"), AccountStatus.APPROVED);
        givenAccount(checking);
        givenOwnership(checking, customer);
        givenAccount(rich);

        assertThrows(ValidationException.class,
                () -> service.transfer(customer, checking.getId(), rich.getId(), new BigDecimal("0.01")));

        verifyNoAccountChanges();
    }

    @Test
    void overdraftsAreRejectedForWithdrawalsAndTransfers() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        givenAccount(recipient);
        BigDecimal tooMuch = new BigDecimal("100.01");

        assertThrows(ValidationException.class, () -> service.withdraw(customer, checking.getId(), tooMuch));
        assertThrows(ValidationException.class,
                () -> service.transfer(customer, checking.getId(), recipient.getId(), tooMuch));

        verifyNoAccountChanges();
    }

    @Test
    void customerCannotMutateSomeoneElsesAccount() {
        givenAccount(checking);
        givenAccount(recipient);

        assertThrows(ValidationException.class,
                () -> service.deposit(customer, recipient.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.withdraw(customer, recipient.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.transfer(customer, recipient.getId(), checking.getId(), BigDecimal.ONE));

        verifyNoAccountChanges();
    }

    @Test
    void pendingAndDeniedAccountsCannotTransact() {
        givenAccount(recipient);
        givenAccount(checking);
        givenOwnership(checking, customer);
        for (AccountStatus status : new AccountStatus[]{AccountStatus.PENDING, AccountStatus.DENIED, AccountStatus.CLOSED}) {
            long id = status == AccountStatus.PENDING ? 30 : 40;
            BankAccountEntity inactive = new BankAccountEntity(id, customer.getId(), new BigDecimal("0.00"), status);
            givenAccount(inactive);
            givenOwnership(inactive, customer);

            assertThrows(ValidationException.class,
                    () -> service.deposit(customer, inactive.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class,
                    () -> service.withdraw(customer, inactive.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class,
                    () -> service.transfer(customer, inactive.getId(), recipient.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class,
                    () -> service.transfer(customer, checking.getId(), inactive.getId(), BigDecimal.ONE));
        }
        verifyNoAccountChanges();
    }

    @Test
    void sameAccountTransferIsRejectedBeforeReadingAccounts() {
        assertThrows(ValidationException.class,
                () -> service.transfer(customer, checking.getId(), checking.getId(), BigDecimal.ONE));

        verifyNoInteractions(users, accounts);
    }

    @Test
    void absentAndInvalidAccountIdsAreRejected() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        when(accounts.findLockedById(999L)).thenReturn(Optional.empty());
        for (long id : new long[]{0, -1, 999}) {
            assertThrows(ValidationException.class, () -> service.deposit(customer, id, BigDecimal.ONE));
            assertThrows(ValidationException.class, () -> service.withdraw(customer, id, BigDecimal.ONE));
            assertThrows(ValidationException.class,
                    () -> service.transfer(customer, checking.getId(), id, BigDecimal.ONE));
            assertThrows(ValidationException.class, () -> service.reviewApplication(employee, id, true));
        }
        verifyNoAccountChanges();
    }

    @Test
    void employeeCanListCustomerPersonalInformation() {
        List<UserEntity> customers = Arrays.asList(customer, otherCustomer);
        when(users.findAllByRoleOrderByIdAsc(Role.CUSTOMER)).thenReturn(customers);

        assertSame(customers, service.getCustomers(employee));

        verify(users).findAllByRoleOrderByIdAsc(Role.CUSTOMER);
        verifyNoInteractions(accounts);
    }

    @Test
    void employeeCanViewCustomerAccountsAndBalance() {
        List<BankAccountEntity> owned = Arrays.asList(checking);
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(accounts.findOwnedByUserId(customer.getId())).thenReturn(owned);

        assertSame(owned, service.getCustomerAccounts(employee, customer.getId()));

        verify(users).findById(customer.getId());
        verify(accounts).findOwnedByUserId(customer.getId());
    }

    @Test
    void employeeCanListPendingApplications() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        List<BankAccountEntity> pendingApplications = Arrays.asList(pending);
        when(accounts.findAllByStatusOrderByIdAsc(AccountStatus.PENDING)).thenReturn(pendingApplications);

        assertSame(pendingApplications, service.getPendingApplications(employee));

        verify(accounts).findAllByStatusOrderByIdAsc(AccountStatus.PENDING);
    }

    @Test
    void employeeCanApproveAnApplication() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        givenAccount(pending);

        assertSame(pending, service.reviewApplication(employee, pending.getId(), true));
        assertEquals(AccountStatus.APPROVED, pending.getStatus());
    }

    @Test
    void employeeCanDenyAnApplication() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        givenAccount(pending);

        assertSame(pending, service.reviewApplication(employee, pending.getId(), false));
        assertEquals(AccountStatus.DENIED, pending.getStatus());
    }

    @Test
    void decidedApplicationsCannotBeReviewedAgain() {
        BankAccountEntity denied = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.DENIED);
        givenAccount(checking);
        givenAccount(denied);

        assertThrows(ValidationException.class, () -> service.reviewApplication(employee, checking.getId(), false));
        assertThrows(ValidationException.class, () -> service.reviewApplication(employee, denied.getId(), true));

        verifyNoAccountChanges();
    }

    @Test
    void nonexistentAndEmployeeCustomerLookupsAreRejected() {
        when(users.findById(999L)).thenReturn(Optional.empty());
        when(users.findById(employee.getId())).thenReturn(Optional.of(employee));

        assertThrows(ValidationException.class, () -> service.getCustomerAccounts(employee, 999));
        assertThrows(ValidationException.class, () -> service.getCustomerAccounts(employee, employee.getId()));

        verifyNoInteractions(accounts);
    }

    @Test
    void customerCannotUseEmployeeOperations() {
        assertThrows(ValidationException.class, () -> service.getCustomers(customer));
        assertThrows(ValidationException.class, () -> service.getCustomerAccounts(customer, otherCustomer.getId()));
        assertThrows(ValidationException.class, () -> service.getPendingApplications(customer));
        assertThrows(ValidationException.class, () -> service.reviewApplication(customer, checking.getId(), true));

        verifyNoInteractions(users, accounts);
    }

    @Test
    void employeeCannotUseCustomerOperations() {
        assertThrows(ValidationException.class, () -> service.applyForAccount(employee));
        assertThrows(ValidationException.class, () -> service.getMyAccounts(employee));
        assertThrows(ValidationException.class, () -> service.deposit(employee, checking.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class, () -> service.withdraw(employee, checking.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.transfer(employee, checking.getId(), recipient.getId(), BigDecimal.ONE));

        verifyNoInteractions(users, accounts);
    }

    @Test
    void unauthenticatedAndUnpersistedUsersAreRejected() {
        UserEntity unpersisted = new UserEntity(0, "new", "hash", "A", "B", "a@example.com", Role.CUSTOMER);

        assertThrows(ValidationException.class, () -> service.applyForAccount(null));
        assertThrows(ValidationException.class, () -> service.getCustomers(null));
        assertThrows(ValidationException.class, () -> service.getMyAccounts(unpersisted));

        verifyNoInteractions(users, accounts);
    }

    @Test
    void jointApplicationUsesTwoDifferentExistingCustomers() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        when(users.findByUsername("bob")).thenReturn(Optional.of(otherCustomer));
        when(accounts.saveAndFlush(any(BankAccountEntity.class))).thenReturn(pending);

        assertSame(pending, service.applyForJointAccount(customer, "  BOB  "));

        verify(users).findByUsername("bob");
        verify(users).findById(customer.getId());
        verify(accounts).saveAndFlush(any(BankAccountEntity.class));
    }

    @Test
    void invalidJointOwnerUsernamesAreRejectedBeforeDatabaseAccess() {
        String[] invalid = {null, "", "   ", "ab", "not a username", "bob!",
                "abcdefghijklmnopqrstuvwxyzabcdefghijklmnopqrstuvwxyz"};
        for (String username : invalid) {
            assertThrows(ValidationException.class, () -> service.applyForJointAccount(customer, username));
        }
        verifyNoInteractions(users, accounts);
    }

    @Test
    void jointOwnerMustAlreadyBeRegistered() {
        when(users.findByUsername("unknown")).thenReturn(Optional.empty());

        assertThrows(ValidationException.class, () -> service.applyForJointAccount(customer, "unknown"));

        verify(users).findByUsername("unknown");
        verifyNoInteractions(accounts);
    }

    @Test
    void employeeCannotBeNamedAsAJointOwner() {
        when(users.findByUsername("staff")).thenReturn(Optional.of(employee));

        assertThrows(ValidationException.class, () -> service.applyForJointAccount(customer, "staff"));

        verifyNoAccountChanges();
    }

    @Test
    void jointOwnerMustHaveAPersistedCustomerId() {
        UserEntity unpersisted = new UserEntity(0, "new", "hash", "A", "B", "a@example.com", Role.CUSTOMER);
        when(users.findByUsername("new")).thenReturn(Optional.of(unpersisted));

        assertThrows(ValidationException.class, () -> service.applyForJointAccount(customer, "new"));

        verifyNoAccountChanges();
    }

    @Test
    void customerCannotNameThemselvesAsTheSecondOwner() {
        when(users.findByUsername("alice")).thenReturn(Optional.of(customer));

        assertThrows(ValidationException.class, () -> service.applyForJointAccount(customer, " ALICE "));

        verifyNoAccountChanges();
    }

    @Test
    void jointApplicationRequiresACustomerLogin() {
        UserEntity unpersisted = new UserEntity(0, "new", "hash", "A", "B", "a@example.com", Role.CUSTOMER);
        for (UserEntity actor : new UserEntity[]{null, employee, unpersisted}) {
            assertThrows(ValidationException.class, () -> service.applyForJointAccount(actor, "bob"));
        }
        verifyNoInteractions(users, accounts);
    }

    @Test
    void coownerCanDepositEvenWhenTheyAreNotTheOriginalApplicant() {
        givenAccount(checking);
        givenOwnership(checking, otherCustomer);

        assertSame(checking, service.deposit(otherCustomer, checking.getId(), new BigDecimal("5.00")));

        assertNotEquals(otherCustomer.getId(), checking.getUserId());
        assertEquals(new BigDecimal("105.00"), checking.getBalance());
        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
    }

    @Test
    void coownerCanWithdrawFromTheSharedBalance() {
        givenAccount(checking);
        givenOwnership(checking, otherCustomer);

        assertSame(checking, service.withdraw(otherCustomer, checking.getId(), new BigDecimal("10.00")));

        assertEquals(new BigDecimal("90.00"), checking.getBalance());
        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
    }

    @Test
    void coownerCanTransferFromTheSharedBalance() {
        givenAccount(checking);
        givenAccount(recipient);
        givenOwnership(checking, otherCustomer);

        service.transfer(otherCustomer, checking.getId(), recipient.getId(), new BigDecimal("25.00"));

        assertEquals(new BigDecimal("75.00"), checking.getBalance());
        assertEquals(new BigDecimal("45.00"), recipient.getBalance());
        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
    }

    @Test
    void coownersCannotTransactUntilTheJointApplicationIsApproved() {
        givenAccount(recipient);
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        givenAccount(pending);
        givenOwnership(pending, otherCustomer);

        assertThrows(ValidationException.class,
                () -> service.deposit(otherCustomer, pending.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.withdraw(otherCustomer, pending.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.transfer(otherCustomer, pending.getId(), recipient.getId(), BigDecimal.ONE));

        verifyNoAccountChanges();
    }

    @Test
    void applicantIdDoesNotBypassAMissingOwnershipRecord() {
        givenAccount(recipient);
        givenAccount(checking);

        assertThrows(ValidationException.class,
                () -> service.deposit(customer, checking.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.withdraw(customer, checking.getId(), BigDecimal.ONE));
        assertThrows(ValidationException.class,
                () -> service.transfer(customer, checking.getId(), recipient.getId(), BigDecimal.ONE));

        verify(accounts, times(3)).isOwner(checking.getId(), customer.getId());
        verifyNoAccountChanges();
    }

    @Test
    void accountListingIncludesAccountsWhereTheCustomerIsACoowner() {
        List<BankAccountEntity> shared = Arrays.asList(checking);
        when(accounts.findOwnedByUserId(otherCustomer.getId())).thenReturn(shared);

        assertSame(shared, service.getMyAccounts(otherCustomer));

        assertNotEquals(otherCustomer.getId(), checking.getUserId());
        verify(accounts).findOwnedByUserId(otherCustomer.getId());
        verify(accounts, never()).findOwnedByUserId(customer.getId());
    }

    @Test
    void coownerCanViewAllAccountHolderUsernames() {
        givenAccount(checking);
        givenOwnership(checking, otherCustomer);
        List<String> names = Arrays.asList("alice", "bob");
        when(accounts.findOwnerUsernames(checking.getId())).thenReturn(names);

        assertSame(names, service.getAccountOwnerUsernames(otherCustomer, checking.getId()));

        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
        verify(accounts).findOwnerUsernames(checking.getId());
    }

    @Test
    void employeeCanViewHolderUsernamesForAPendingAccountWithoutBeingAnOwner() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        givenAccount(pending);
        List<String> names = Arrays.asList("alice", "bob");
        when(accounts.findOwnerUsernames(pending.getId())).thenReturn(names);

        assertSame(names, service.getAccountOwnerUsernames(employee, pending.getId()));

        verify(accounts, never()).isOwner(anyLong(), anyLong());
        verify(accounts).findOwnerUsernames(pending.getId());
    }

    @Test
    void outsidersCannotViewAccountHolderUsernames() {
        givenAccount(recipient);

        assertThrows(ValidationException.class,
                () -> service.getAccountOwnerUsernames(customer, recipient.getId()));

        verify(accounts).isOwner(recipient.getId(), customer.getId());
        verify(accounts, never()).findOwnerUsernames(anyLong());
        verifyNoAccountChanges();
    }

    @Test
    void ownerUsernameLookupRequiresAPersistedLoginWithARecognizedRole() {
        UserEntity unpersisted = new UserEntity(0, "new", "hash", "A", "B", "a@example.com", Role.CUSTOMER);
        UserEntity noRole = new UserEntity(4, "unknown", "hash", "A", "B", "a@example.com", null);
        for (UserEntity actor : new UserEntity[]{null, unpersisted, noRole}) {
            assertThrows(ValidationException.class,
                    () -> service.getAccountOwnerUsernames(actor, checking.getId()));
        }
        verifyNoInteractions(users, accounts);
    }

    @Test
    void ownerUsernameLookupRejectsInvalidAndMissingAccounts() {
        when(accounts.findById(999L)).thenReturn(Optional.empty());
        for (long accountId : new long[]{0, -1, 999}) {
            assertThrows(ValidationException.class,
                    () -> service.getAccountOwnerUsernames(employee, accountId));
        }
        verify(accounts, never()).findOwnerUsernames(anyLong());
        verify(accounts, never()).isOwner(anyLong(), anyLong());
    }

    @Test
    void adminCanListAllAccountsAndReadAnyAccountWithoutOwnership() {
        UserEntity admin = admin();
        givenAccount(checking);
        when(accounts.findAllByOrderByIdAsc()).thenReturn(List.of(checking, recipient));
        when(accounts.findOwnerUsernames(checking.getId())).thenReturn(List.of("alice"));
        assertEquals(List.of(checking, recipient), service.getMyAccounts(admin));
        assertSame(checking, service.getAccount(admin, checking.getId()));
        assertEquals(List.of("alice"), service.getAccountOwnerUsernames(admin, checking.getId()));
        verify(accounts, never()).isOwner(anyLong(), anyLong());
        verify(accounts, never()).findOwnedByUserId(admin.getId());
    }

    @Test
    void adminCanUseStaffViewsAndReviewApplications() {
        UserEntity admin = admin();
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), BigDecimal.ZERO, AccountStatus.PENDING);
        givenAccount(pending);
        when(accounts.findOwnedByUserId(customer.getId())).thenReturn(List.of(checking));
        when(accounts.findAllByStatusOrderByIdAsc(AccountStatus.PENDING)).thenReturn(List.of(pending));
        when(users.findAllByRoleOrderByIdAsc(Role.CUSTOMER)).thenReturn(List.of(customer));
        assertEquals(List.of(customer), service.getCustomers(admin));
        assertEquals(List.of(checking), service.getCustomerAccounts(admin, customer.getId()));
        assertEquals(List.of(pending), service.getPendingApplications(admin));
        assertEquals(AccountStatus.APPROVED, service.reviewApplication(admin, pending.getId(), true).getStatus());
    }

    @Test
    void adminCanDepositWithdrawAndTransferBetweenAccountsTheyDoNotOwn() {
        givenAccount(checking);
        givenAccount(recipient);
        service.deposit(admin(), checking.getId(), new BigDecimal("10"));
        service.withdraw(admin(), checking.getId(), new BigDecimal("20"));
        service.transfer(admin(), recipient.getId(), checking.getId(), new BigDecimal("5"));
        assertEquals(new BigDecimal("95.00"), checking.getBalance());
        assertEquals(new BigDecimal("15.00"), recipient.getBalance());
        verify(accounts, never()).isOwner(anyLong(), anyLong());
    }

    @Test
    void adminMustStillObeyMoneyAndApprovalRules() {
        givenAccount(checking);
        givenAccount(recipient);
        assertThrows(ValidationException.class, () -> service.deposit(admin(), checking.getId(), BigDecimal.ZERO));
        assertThrows(ValidationException.class, () -> service.withdraw(admin(), checking.getId(), new BigDecimal("101")));
        for (AccountStatus status : List.of(AccountStatus.PENDING, AccountStatus.DENIED, AccountStatus.CLOSED)) {
            BankAccountEntity inactive = new BankAccountEntity(30, customer.getId(), BigDecimal.ZERO, status);
            givenAccount(inactive);
            assertThrows(ValidationException.class, () -> service.deposit(admin(), inactive.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class, () -> service.withdraw(admin(), inactive.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class, () -> service.transfer(admin(), inactive.getId(), recipient.getId(), BigDecimal.ONE));
            assertThrows(ValidationException.class, () -> service.transfer(admin(), checking.getId(), inactive.getId(), BigDecimal.ONE));
            if (status != AccountStatus.PENDING) {
                assertThrows(ValidationException.class, () -> service.reviewApplication(admin(), inactive.getId(), true));
            }
        }
        verifyNoAccountChanges();
    }

    @Test
    void closureRequiresAdminBeforeLookingUpTheAccount() {
        UserEntity unpersistedAdmin = new UserEntity(0, "admin", "hash", "A", "B", "a@example.com", Role.ADMIN);
        UserEntity noRole = new UserEntity(9, "unknown", "hash", "A", "B", "a@example.com", null);
        for (UserEntity actor : new UserEntity[]{null, customer, employee, unpersistedAdmin, noRole}) {
            assertThrows(ForbiddenException.class, () -> service.closeAccount(actor, checking.getId()));
        }
        verifyNoInteractions(accounts);
    }

    @Test
    void nonzeroBalanceCannotBeClosedOrReachTheStoredProcedure() {
        givenAccount(checking);
        assertThrows(ValidationException.class, () -> service.closeAccount(admin(), checking.getId()));
        verify(accounts, never()).closeAccount(anyLong());
        verifyNoAccountChanges();
    }

    @Test
    void closureCallsTheProcedureAndRefreshesTheResultWithoutDeletingHistory() {
        BankAccountEntity empty = new BankAccountEntity(30, customer.getId(), BigDecimal.ZERO, AccountStatus.APPROVED);
        givenAccount(empty);
        doAnswer(invocation -> { empty.setStatus(AccountStatus.CLOSED); return null; })
                .when(accounts).closeAccount(empty.getId());
        assertSame(empty, service.closeAccount(admin(), empty.getId()));
        assertEquals(AccountStatus.CLOSED, empty.getStatus());
        var order = inOrder(accounts, entityManager);
        order.verify(accounts).findLockedById(empty.getId());
        order.verify(entityManager).refresh(empty, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        order.verify(accounts).closeAccount(empty.getId());
        order.verify(entityManager).refresh(empty, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        verify(accounts, never()).delete(any(BankAccountEntity.class));
    }

    @Test
    void nullUnpersistedAndRolelessCallersCannotUseExpandedAccountOperations() {
        UserEntity unpersisted = new UserEntity(0, "admin", "hash", "A", "B", "a@example.com", Role.ADMIN);
        UserEntity noRole = new UserEntity(9, "unknown", "hash", "A", "B", "a@example.com", null);
        for (UserEntity actor : new UserEntity[]{null, unpersisted, noRole}) {
            assertThrows(ValidationException.class, () -> service.getMyAccounts(actor));
            assertThrows(ValidationException.class, () -> service.getPendingApplications(actor));
        }
        verifyNoInteractions(accounts);
    }

    private UserEntity admin() {
        return new UserEntity(4, "admin", "hash", "Ada", "Admin", "admin@example.com", Role.ADMIN);
    }

    private void givenAccount(BankAccountEntity account) {
        lenient().when(accounts.findById(account.getId())).thenReturn(Optional.of(account));
        lenient().when(accounts.findLockedById(account.getId())).thenReturn(Optional.of(account));
        originalBalances.putIfAbsent(account, account.getBalance());
        originalStatuses.putIfAbsent(account, account.getStatus());
    }

    private void givenOwnership(BankAccountEntity account, UserEntity owner) {
        lenient().when(accounts.isOwner(account.getId(), owner.getId())).thenReturn(true);
    }

    private void verifyNoAccountChanges() {
        originalBalances.forEach((account, balance) -> assertEquals(balance, account.getBalance()));
        originalStatuses.forEach((account, status) -> assertEquals(status, account.getStatus()));
        verify(accounts, never()).saveAndFlush(any(BankAccountEntity.class));
    }
}
