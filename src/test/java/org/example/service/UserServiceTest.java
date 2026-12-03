package org.example.service;

import org.example.controller.dto.CreateUserRequest;
import org.example.controller.dto.UserResponse;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ForbiddenException;
import org.example.exception.NotFoundException;
import org.example.exception.ValidationException;
import org.example.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Tests customer registration DTOs and staff access to personal information with mocked services and persistence. */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    @Mock private AuthService auth;
    @Mock private UserRepository users;
    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(auth, users);
    }

    @Test
    void registrationUsesExistingValidationAndReturnsOnlyPersonalInformation() {
        CreateUserRequest request = new CreateUserRequest("alice", "good-password1", "Alice", "Baker", "a@example.com");
        when(auth.registerCustomer("alice", "good-password1", "Alice", "Baker", "a@example.com"))
                .thenReturn(user(1, Role.CUSTOMER));

        UserResponse result = service.registerCustomer(request);

        assertEquals(new UserResponse(1, "alice", "Alice", "Baker", "a@example.com", Role.CUSTOMER), result);
        verifyNoInteractions(users);
    }

    @Test
    void adminEmployeeRegistrationUsesAuthValidationAndReturnsAnEmployeeDto() {
        UserEntity admin = user(10, Role.ADMIN);
        CreateUserRequest request = new CreateUserRequest("alice", "good-password1", "Alice", "Baker", "a@example.com");
        when(auth.registerEmployee(admin, "alice", "good-password1", "Alice", "Baker", "a@example.com"))
                .thenReturn(user(2, Role.EMPLOYEE));

        assertEquals(new UserResponse(2, "alice", "Alice", "Baker", "a@example.com", Role.EMPLOYEE),
                service.registerEmployee(admin, request));
        verifyNoInteractions(users);
    }

    @Test
    void employeeProvisioningRejectsEveryActorExceptAPersistedAdmin() {
        CreateUserRequest request = new CreateUserRequest("alice", "good-password1", "Alice", "Baker", "a@example.com");
        for (UserEntity actor : new UserEntity[]{null, user(0, Role.ADMIN), user(10, Role.CUSTOMER),
                user(10, Role.EMPLOYEE), user(10, null)}) {
            assertThrows(ForbiddenException.class, () -> service.registerEmployee(actor, request));
        }
        verifyNoInteractions(auth, users);
    }

    @Test
    void employeesAndAdminsCanReadCustomerPersonalInformation() {
        when(users.findAllByRoleOrderByIdAsc(Role.CUSTOMER)).thenReturn(List.of(user(1, Role.CUSTOMER)));
        when(users.findById(1L)).thenReturn(Optional.of(user(1, Role.CUSTOMER)));

        for (Role role : new Role[]{Role.EMPLOYEE, Role.ADMIN}) {
            assertEquals(1, service.listAllCustomerPersonalInformation(user(10, role)).size());
            assertEquals("a@example.com", service.getCustomerPersonalInformation(user(10, role), 1).email());
        }
    }

    @Test
    void customersAndUnpersistedUsersCannotReadOtherCustomers() {
        for (UserEntity actor : new UserEntity[]{null, user(1, Role.CUSTOMER), user(0, Role.EMPLOYEE),
                user(0, Role.ADMIN), user(10, null)}) {
            assertThrows(ForbiddenException.class, () -> service.listAllCustomerPersonalInformation(actor));
            assertThrows(ForbiddenException.class, () -> service.getCustomerPersonalInformation(actor, 1));
        }
        verifyNoInteractions(users);
    }

    @Test
    void missingCustomersAndStaffTargetsReturnTheSameNotFoundError() {
        when(users.findById(99L)).thenReturn(Optional.empty());
        when(users.findById(10L)).thenReturn(Optional.of(user(10, Role.EMPLOYEE)));
        when(users.findById(11L)).thenReturn(Optional.of(user(11, Role.ADMIN)));

        for (long id : new long[]{99, 10, 11}) {
            assertEquals("Customer not found.", assertThrows(NotFoundException.class,
                    () -> service.getCustomerPersonalInformation(user(20, Role.EMPLOYEE), id)).getMessage());
        }
    }

    @Test
    void invalidCustomerIdsFailBeforePersistence() {
        for (long id : new long[]{0, -1}) {
            assertThrows(ValidationException.class, () -> service.getCustomerPersonalInformation(user(10, Role.ADMIN), id));
        }
        verifyNoInteractions(users);
    }

    @Test
    void emptyCustomerListIsValid() {
        when(users.findAllByRoleOrderByIdAsc(Role.CUSTOMER)).thenReturn(List.of());
        assertTrue(service.listAllCustomerPersonalInformation(user(10, Role.EMPLOYEE)).isEmpty());
    }

    private UserEntity user(long id, Role role) {
        return new UserEntity(id, "alice", "private-hash", "Alice", "Baker", "a@example.com", role);
    }
}
