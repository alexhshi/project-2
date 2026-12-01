package org.example.controller;

import jakarta.validation.Valid;
import org.example.controller.dto.CreateUserRequest;
import org.example.controller.dto.UserResponse;
import org.example.service.UserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public customer registration and staff-only personal-information views.
 * UserResponse excludes credentials and JPA relationships; UserService enforces permissions.
 */
@RestController
@RequestMapping("/api/v1/customers")
public class UserController {
    private final UserService users;
    private final BasicAuthentication authentication;

    public UserController(UserService users, BasicAuthentication authentication) {
        this.users = users;
        this.authentication = authentication;
    }

    /**
     * No login is required. The service always assigns CUSTOMER, so request fields cannot grant
     * staff privileges. Returns 201 on success, 400 for invalid input, or 409 for an existing username.
     */
    @PostMapping
    public ResponseEntity<UserResponse> registerCustomer(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(users.registerCustomer(request));
    }

    /**
     * EMPLOYEE and ADMIN can list every CUSTOMER; there is no assigned-customer filter.
     * required=false lets missing credentials reach our helper and produce 401 rather than
     * Spring's missing-header 400. Authenticated customers receive 403.
     */
    @GetMapping
    public ResponseEntity<List<UserResponse>> listAllCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok(users.listAllCustomerPersonalInformation(authentication.authenticate(authorization)));
    }

    /**
     * EMPLOYEE and ADMIN can look up one CUSTOMER. The URL ID is the target, not the caller's identity.
     * Missing customers and staff IDs both return 404 so this route cannot expose staff records.
     */
    @GetMapping("/{customerId}")
    public ResponseEntity<UserResponse> getCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long customerId) {
        return ResponseEntity.ok(users.getCustomerPersonalInformation(authentication.authenticate(authorization), customerId));
    }
}
