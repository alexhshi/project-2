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
 * Exposes customer registration and customer personal-information routes under /api/v1/customers.
 * Spring converts request JSON into request DTOs and response DTOs into JSON.
 * Business rules and persistence are delegated to UserService; passwords and hashes are excluded
 * from UserResponse. ApiExceptionHandler converts application exceptions into HTTP error responses.
 */
@RestController
@RequestMapping("/api/v1/customers")
public class UserController {
    private final UserService users;
    private final BasicAuthentication authentication;

    /** Spring injects the user service and the helper that verifies HTTP Basic credentials. */
    public UserController(UserService users, BasicAuthentication authentication) {
        this.users = users;
        this.authentication = authentication;
    }

    /**
     * POST /api/v1/customers: publicly registers a new CUSTOMER; no login is required.
     * RequestBody reads the registration JSON, and Valid checks the DTO's validation annotations
     * before this method runs. The service applies the remaining validation and hashes the password.
     * Public registration cannot grant EMPLOYEE or ADMIN. Invalid input returns 400;
     * an already registered username returns 409.
     *
     * @param request registration details, including the username and original password
     * @return 201 Created with the new customer's personal-information DTO
     */
    @PostMapping
    public ResponseEntity<UserResponse> registerCustomer(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(users.registerCustomer(request));
    }

    /**
     * GET /api/v1/customers: lists every customer's personal information for an EMPLOYEE or ADMIN.
     * BasicAuthentication verifies the caller's credentials; UserService checks the stored role.
     * Missing/invalid credentials return 401, and an authenticated customer receives 403.
     * The header uses required=false so missing credentials reach our authentication helper
     * and produce 401 instead of Spring treating the missing header as a 400 request error.
     *
     * @param authorization the Authorization header containing HTTP Basic credentials, or null
     * @return 200 OK with customer DTOs; an empty list is valid, and staff records are excluded
     */
    @GetMapping
    public ResponseEntity<List<UserResponse>> listAllCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok(users.listAllCustomerPersonalInformation(authentication.authenticate(authorization)));
    }

    /**
     * GET /api/v1/customers/{customerId}: returns one customer's personal information to staff.
     * PathVariable reads the customer ID from the URL; it does not identify the caller.
     * The caller is authenticated from the Authorization header and must be EMPLOYEE or ADMIN.
     * Invalid IDs return 400; a missing customer or an ID belonging to staff returns 404.
     * Missing/invalid credentials return 401, and authenticated customers receive 403.
     *
     * @param authorization the Authorization header containing HTTP Basic credentials, or null
     * @param customerId the ID of the customer whose information is requested
     * @return 200 OK with the requested customer's personal-information DTO
     */
    @GetMapping("/{customerId}")
    public ResponseEntity<UserResponse> getCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long customerId) {
        return ResponseEntity.ok(users.getCustomerPersonalInformation(authentication.authenticate(authorization), customerId));
    }
}
