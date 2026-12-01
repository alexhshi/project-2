package org.example.service;

import org.example.controller.dto.CreateUserRequest;
import org.example.controller.dto.UserResponse;
import org.example.entity.Role;
import org.example.entity.UserEntity;
import org.example.exception.ForbiddenException;
import org.example.exception.NotFoundException;
import org.example.exception.ValidationException;
import org.example.repository.UserDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Registers customers and checks staff permissions before returning customer personal-information DTOs. */
@Service
public class UserService {
    private final AuthService auth;
    private final UserDao users;

    public UserService(AuthService auth, UserDao users) {
        this.auth = auth;
        this.users = users;
    }

    @Transactional
    public UserResponse registerCustomer(CreateUserRequest request) {
        return UserResponse.from(auth.registerCustomer(request.getUsername(), request.getPassword(),
                request.getFirstName(), request.getLastName(), request.getEmail()));
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listAllCustomerPersonalInformation(UserEntity actor) {
        requireStaff(actor);
        return users.findCustomers().stream().map(UserResponse::from).toList();
    }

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

    private void requireStaff(UserEntity actor) {
        if (actor == null || actor.getId() <= 0 || actor.getRole() == null || !actor.getRole().isStaff()) {
            throw new ForbiddenException("An employee or admin login is required to view customer information.");
        }
    }
}
