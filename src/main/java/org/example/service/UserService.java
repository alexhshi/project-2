package org.example.service;

import org.example.controller.dto.CreateUserRequest;
import org.example.controller.dto.UserResponse;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ForbiddenException;
import org.example.exception.NotFoundException;
import org.example.exception.ValidationException;
import org.example.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Controls customer-information access and returns DTOs without exposing persisted credentials.
 * Credential validation and hashing stay in AuthService.
 */
@Service
public class UserService {
    private final AuthService auth;
    private final UserRepository users;

    public UserService(AuthService auth, UserRepository users) {
        this.auth = auth;
        this.users = users;
    }

    @Transactional
    public UserResponse registerCustomer(CreateUserRequest request) {
        return UserResponse.from(auth.registerCustomer(request.getUsername(), request.getPassword(),
                request.getFirstName(), request.getLastName(), request.getEmail()));
    }

    /**
     * Called by UserController's protected employee-registration route. Only ADMIN may provision
     * employees through HTTP; AuthService still owns validation, hashing and EMPLOYEE assignment.
     */
    @Transactional
    public UserResponse registerEmployee(UserEntity actor, CreateUserRequest request) {
        if (actor == null || actor.getId() <= 0 || actor.getRole() != Role.ADMIN) {
            throw new ForbiddenException("An admin login is required to create an employee.");
        }
        return UserResponse.from(auth.registerEmployee(actor, request.getUsername(), request.getPassword(),
                request.getFirstName(), request.getLastName(), request.getEmail()));
    }

    /**
     * Lets EMPLOYEE and ADMIN callers read every CUSTOMER's personal information.
     * There is no employee-to-customer assignment filter; staff users are excluded from the results.
     */
    @Transactional(readOnly = true)
    public List<UserResponse> listAllCustomerPersonalInformation(UserEntity actor) {
        requireStaff(actor);
        return users.findAllByRoleOrderByIdAsc(Role.CUSTOMER).stream().map(UserResponse::from).toList();
    }

    private void requireStaff(UserEntity actor) {
        if (actor == null || actor.getId() <= 0 || actor.getRole() == null || !actor.getRole().isStaff()) {
            throw new ForbiddenException("An employee or admin login is required to view customer information.");
        }
    }

    /**
     * Returns one CUSTOMER to a staff caller. Staff IDs and missing IDs both produce not-found errors,
     * keeping this route restricted to customer records rather than exposing employee/admin details.
     */
    @Transactional(readOnly = true)
    public UserResponse getCustomerPersonalInformation(UserEntity actor, long customerId) {
        requireStaff(actor);
        if (customerId <= 0) {
            throw new ValidationException("Customer ID must be positive.");
        }
        UserEntity customer = users.findById(customerId)
                .filter(user -> user.getRole() == Role.CUSTOMER)
                .orElseThrow(() -> new NotFoundException("Customer not found."));
        return UserResponse.from(customer);
    }
}
