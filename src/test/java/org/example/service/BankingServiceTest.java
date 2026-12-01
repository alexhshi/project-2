package org.example.service;

import org.example.exception.ValidationException;
import org.example.entity.BankAccountEntity;
import org.example.entity.AccountStatus;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.repository.BankAccountDao;
import org.example.repository.UserDao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tests account ownership, role checks, application decisions, and money rules with mocked repositories. */
@ExtendWith(MockitoExtension.class)
class BankingServiceTest {
    @Mock
    private UserDao users;
    @Mock
    private BankAccountDao accounts;

    private BankingService service;
    private UserEntity customer;
    private UserEntity otherCustomer;
    private UserEntity employee;
    private BankAccountEntity checking;
    private BankAccountEntity recipient;

    @BeforeEach
    void setUp() {
        service = new BankingService(users, accounts);
        customer = new UserEntity(1, "alice", "hash", "Alice", "Baker", "a@example.com", Role.CUSTOMER);
        otherCustomer = new UserEntity(2, "bob", "hash", "Bob", "Smith", "b@example.com", Role.CUSTOMER);
        employee = new UserEntity(3, "staff", "hash", "Emma", "Staff", "e@example.com", Role.EMPLOYEE);
        checking = new BankAccountEntity(10, customer.getId(), new BigDecimal("100.00"), AccountStatus.APPROVED);
        recipient = new BankAccountEntity(20, otherCustomer.getId(), new BigDecimal("20.00"), AccountStatus.APPROVED);
    }

    @Test
    void applicationIsCreatedForTheLoggedInCustomer() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        when(accounts.create(customer.getId())).thenReturn(pending);

        assertSame(pending, service.applyForAccount(customer));

        verify(accounts).create(customer.getId());
        verifyNoInteractions(users);
    }

    @Test
    void customerAccountsAreLookedUpUsingTheLoggedInCustomerId() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        List<BankAccountEntity> owned = Arrays.asList(checking, pending);
        when(accounts.findByUserId(customer.getId())).thenReturn(owned);

        assertSame(owned, service.getMyAccounts(customer));

        verify(accounts).findByUserId(customer.getId());
        verify(accounts, never()).findByUserId(otherCustomer.getId());
    }

    @Test
    void depositForwardsTheExactAmountAndReturnsTheUpdatedAccount() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        BigDecimal amount = new BigDecimal("10.25");
        BankAccountEntity updated = new BankAccountEntity(10, customer.getId(), new BigDecimal("110.25"), AccountStatus.APPROVED);
        when(accounts.deposit(checking.getId(), amount)).thenReturn(updated);

        assertSame(updated, service.deposit(customer, checking.getId(), amount));

        verify(accounts).deposit(checking.getId(), amount);
        verify(accounts, never()).withdraw(anyLong(), any());
    }

    @Test
    void wholeDollarAmountIsNormalizedToCents() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        BankAccountEntity updated = new BankAccountEntity(10, customer.getId(), new BigDecimal("101.00"), AccountStatus.APPROVED);
        when(accounts.deposit(checking.getId(), new BigDecimal("1.00"))).thenReturn(updated);

        assertSame(updated, service.deposit(customer, checking.getId(), BigDecimal.ONE));

        verify(accounts).deposit(checking.getId(), new BigDecimal("1.00"));
    }

    @Test
    void withdrawalCanEmptyAnAccount() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        BigDecimal amount = new BigDecimal("100.00");
        BankAccountEntity empty = new BankAccountEntity(10, customer.getId(), new BigDecimal("0.00"), AccountStatus.APPROVED);
        when(accounts.withdraw(checking.getId(), amount)).thenReturn(empty);

        assertSame(empty, service.withdraw(customer, checking.getId(), amount));

        verify(accounts).withdraw(checking.getId(), amount);
        verify(accounts, never()).deposit(anyLong(), any());
    }

    @Test
    void transferToAnotherCustomerUsesOneAtomicRepositoryOperation() {
        givenAccount(checking);
        givenOwnership(checking, customer);
        givenAccount(recipient);
        BigDecimal amount = new BigDecimal("35.75");

        service.transfer(customer, checking.getId(), recipient.getId(), amount);

        verify(accounts).transfer(checking.getId(), recipient.getId(), amount);
        verify(accounts, never()).withdraw(anyLong(), any());
        verify(accounts, never()).deposit(anyLong(), any());
    }

    @Test
    void transferCanSendBetweenOwnAccountsAndNormalizesTheAmount() {
        BankAccountEntity savings = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.APPROVED);
        givenAccount(checking);
        givenAccount(savings);
        givenOwnership(checking, customer);

        service.transfer(customer, checking.getId(), savings.getId(), new BigDecimal("100"));

        verify(accounts).transfer(checking.getId(), savings.getId(), new BigDecimal("100.00"));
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
        BigDecimal maximum = new BigDecimal("99999999999999999.99");
        BankAccountEntity updated = new BankAccountEntity(30, customer.getId(), maximum, AccountStatus.APPROVED);
        givenAccount(empty);
        givenOwnership(empty, customer);
        when(accounts.deposit(empty.getId(), maximum)).thenReturn(updated);

        assertSame(updated, service.deposit(customer, empty.getId(), maximum));

        verify(accounts).deposit(empty.getId(), maximum);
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
        givenAccount(checking);
        givenOwnership(checking, customer);
        for (AccountStatus status : new AccountStatus[]{AccountStatus.PENDING, AccountStatus.DENIED}) {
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
        when(accounts.findById(999)).thenReturn(Optional.empty());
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
        when(users.findCustomers()).thenReturn(customers);

        assertSame(customers, service.getCustomers(employee));

        verify(users).findCustomers();
        verifyNoInteractions(accounts);
    }

    @Test
    void employeeCanViewCustomerAccountsAndBalance() {
        List<BankAccountEntity> owned = Arrays.asList(checking);
        when(users.findById(customer.getId())).thenReturn(Optional.of(customer));
        when(accounts.findByUserId(customer.getId())).thenReturn(owned);

        assertSame(owned, service.getCustomerAccounts(employee, customer.getId()));

        verify(users).findById(customer.getId());
        verify(accounts).findByUserId(customer.getId());
    }

    @Test
    void employeeCanListPendingApplications() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        List<BankAccountEntity> pendingApplications = Arrays.asList(pending);
        when(accounts.findPending()).thenReturn(pendingApplications);

        assertSame(pendingApplications, service.getPendingApplications(employee));

        verify(accounts).findPending();
    }

    @Test
    void employeeCanApproveAnApplication() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        BankAccountEntity approved = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.APPROVED);
        givenAccount(pending);
        when(accounts.updateStatus(pending.getId(), AccountStatus.APPROVED)).thenReturn(approved);

        assertSame(approved, service.reviewApplication(employee, pending.getId(), true));

        verify(accounts).updateStatus(pending.getId(), AccountStatus.APPROVED);
    }

    @Test
    void employeeCanDenyAnApplication() {
        BankAccountEntity pending = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.PENDING);
        BankAccountEntity denied = new BankAccountEntity(30, customer.getId(), new BigDecimal("0.00"), AccountStatus.DENIED);
        givenAccount(pending);
        when(accounts.updateStatus(pending.getId(), AccountStatus.DENIED)).thenReturn(denied);

        assertSame(denied, service.reviewApplication(employee, pending.getId(), false));

        verify(accounts).updateStatus(pending.getId(), AccountStatus.DENIED);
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
        when(users.findById(999)).thenReturn(Optional.empty());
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
        when(accounts.createJoint(customer.getId(), otherCustomer.getId())).thenReturn(pending);

        assertSame(pending, service.applyForJointAccount(customer, "  BOB  "));

        verify(users).findByUsername("bob");
        verify(accounts).createJoint(customer.getId(), otherCustomer.getId());
        verify(accounts, never()).create(anyLong());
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
        BigDecimal amount = new BigDecimal("5.00");
        BankAccountEntity updated = new BankAccountEntity(checking.getId(), customer.getId(), new BigDecimal("105.00"), AccountStatus.APPROVED);
        when(accounts.deposit(checking.getId(), amount)).thenReturn(updated);

        assertSame(updated, service.deposit(otherCustomer, checking.getId(), amount));

        assertNotEquals(otherCustomer.getId(), checking.getUserId());
        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
        verify(accounts).deposit(checking.getId(), amount);
    }

    @Test
    void coownerCanWithdrawFromTheSharedBalance() {
        givenAccount(checking);
        givenOwnership(checking, otherCustomer);
        BigDecimal amount = new BigDecimal("10.00");
        BankAccountEntity updated = new BankAccountEntity(checking.getId(), customer.getId(), new BigDecimal("90.00"), AccountStatus.APPROVED);
        when(accounts.withdraw(checking.getId(), amount)).thenReturn(updated);

        assertSame(updated, service.withdraw(otherCustomer, checking.getId(), amount));

        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
        verify(accounts).withdraw(checking.getId(), amount);
    }

    @Test
    void coownerCanTransferFromTheSharedBalance() {
        givenAccount(checking);
        givenAccount(recipient);
        givenOwnership(checking, otherCustomer);

        service.transfer(otherCustomer, checking.getId(), recipient.getId(), new BigDecimal("25.00"));

        verify(accounts).isOwner(checking.getId(), otherCustomer.getId());
        verify(accounts).transfer(checking.getId(), recipient.getId(), new BigDecimal("25.00"));
    }

    @Test
    void coownersCannotTransactUntilTheJointApplicationIsApproved() {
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
        when(accounts.findByUserId(otherCustomer.getId())).thenReturn(shared);

        assertSame(shared, service.getMyAccounts(otherCustomer));

        assertNotEquals(otherCustomer.getId(), checking.getUserId());
        verify(accounts).findByUserId(otherCustomer.getId());
        verify(accounts, never()).findByUserId(customer.getId());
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
        when(accounts.findById(999)).thenReturn(Optional.empty());
        for (long accountId : new long[]{0, -1, 999}) {
            assertThrows(ValidationException.class,
                    () -> service.getAccountOwnerUsernames(employee, accountId));
        }
        verify(accounts, never()).findOwnerUsernames(anyLong());
        verify(accounts, never()).isOwner(anyLong(), anyLong());
    }

    private void givenAccount(BankAccountEntity account) {
        when(accounts.findById(account.getId())).thenReturn(Optional.of(account));
    }

    private void givenOwnership(BankAccountEntity account, UserEntity owner) {
        when(accounts.isOwner(account.getId(), owner.getId())).thenReturn(true);
    }

    private void verifyNoAccountChanges() {
        verify(accounts, never()).create(anyLong());
        verify(accounts, never()).createJoint(anyLong(), anyLong());
        verify(accounts, never()).deposit(anyLong(), any());
        verify(accounts, never()).withdraw(anyLong(), any());
        verify(accounts, never()).transfer(anyLong(), anyLong(), any());
        verify(accounts, never()).updateStatus(anyLong(), any(AccountStatus.class));
    }
}
