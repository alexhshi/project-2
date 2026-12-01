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

/** Handles customer registration requests and staff requests to view customer personal information. */
@RestController
@RequestMapping("/api/v1/customers")
public class UserController {
    private final UserService users;
    private final BasicAuthentication authentication;

    public UserController(UserService users, BasicAuthentication authentication) {
        this.users = users;
        this.authentication = authentication;
    }

    @PostMapping
    public ResponseEntity<UserResponse> register(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(users.registerCustomer(request));
    }

    @GetMapping
    public ResponseEntity<List<UserResponse>> getCustomers(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok(users.getCustomers(authentication.authenticate(authorization)));
    }

    @GetMapping("/{customerId}")
    public ResponseEntity<UserResponse> getCustomer(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long customerId) {
        return ResponseEntity.ok(users.getCustomer(authentication.authenticate(authorization), customerId));
    }
}
