package org.example.controller;

import jakarta.validation.Valid;
import org.example.controller.dto.CreateUserRequest;
import org.example.controller.dto.UserResponse;
import org.example.exception.DuplicateUsernameException;
import org.example.exception.ForbiddenException;
import org.example.exception.NotFoundException;
import org.example.exception.UnauthorizedException;
import org.example.exception.ValidationException;
import org.example.service.UserService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

/**
 * Public customer registration, admin-only employee registration, and staff-only personal-information views.
 * UserResponse excludes credentials and JPA relationships; UserService enforces permissions.
 * Local exception handlers translate failures from these routes into HTTP responses. Services
 * still throw exceptions so failed transactions roll back before a response is created here.
 */
@RestController
@RequestMapping("/api/v1")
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
    @PostMapping("/customers")
    public ResponseEntity<UserResponse> registerCustomer(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(users.registerCustomer(request));
    }

    /**
     * EMPLOYEE and ADMIN can list every CUSTOMER; there is no assigned-customer filter.
     * required=false lets missing credentials reach our helper and produce 401 rather than
     * Spring's missing-header 400. Authenticated customers receive 403.
     */
    @GetMapping("/customers")
    public ResponseEntity<List<UserResponse>> listAllCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return ResponseEntity.ok(users.listAllCustomerPersonalInformation(authentication.authenticate(authorization)));
    }

    /**
     * EMPLOYEE and ADMIN can look up one CUSTOMER. The URL ID is the target, not the caller's identity.
     * Missing customers and staff IDs both return 404 so this route cannot expose staff records.
     */
    @GetMapping("/customers/{customerId}")
    public ResponseEntity<UserResponse> getCustomerPersonalInformation(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long customerId) {
        return ResponseEntity.ok(users.getCustomerPersonalInformation(authentication.authenticate(authorization), customerId));
    }

    /**
     * ADMIN credentials are required to create an EMPLOYEE. Uses the same request fields as customer
     * registration; the endpoint chooses the role, so adding a role field cannot grant ADMIN.
     * Returns 201, 400 for invalid input, 401 for missing/bad credentials, 403 for other roles,
     * or 409 when the username is already registered.
     */
    @PostMapping("/employees")
    public ResponseEntity<UserResponse> registerEmployee(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(users.registerEmployee(authentication.authenticate(authorization), request));
    }

    /** Returns 409 (Conflict) when registration uses a username that already exists. */
    @ExceptionHandler(DuplicateUsernameException.class)
    ResponseEntity<ProblemDetail> handleDuplicateUsername(DuplicateUsernameException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage());
    }

    /**
     * ResponseEntity sets the HTTP status; ProblemDetail supplies a standard JSON error body
     * with fields such as title, status, and detail (the explanation of what went wrong).
     */
    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }

    /** Returns 400 (Bad Request) when a service rejects invalid input. */
    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemDetail> handleValidation(ValidationException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** Returns 400 (Bad Request) when request fields fail @Valid checks, such as @NotBlank. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> handleInvalidRequestBody(MethodArgumentNotValidException exception) {
        // Only fixed validation messages are included; rejected values may contain credentials.
        String detail = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage()).sorted().findFirst().orElse("Invalid request.");
        return problem(HttpStatus.BAD_REQUEST, detail);
    }

    /** Returns 400 (Bad Request) for unreadable JSON or a customer ID that cannot be converted to a number. */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ProblemDetail> handleMalformedRequest(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "Request body or customer ID is invalid.");
    }

    /**
     * Returns 401 (Unauthorized) for missing, malformed, or incorrect credentials.
     * WWW-Authenticate tells clients to use Basic authentication when retrying.
     */
    @ExceptionHandler(UnauthorizedException.class)
    ResponseEntity<ProblemDetail> handleUnauthorized(UnauthorizedException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"bank\", charset=\"UTF-8\"")
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage()));
    }

    /** Returns 403 (Forbidden) when the authenticated user's role does not allow the operation. */
    @ExceptionHandler(ForbiddenException.class)
    ResponseEntity<ProblemDetail> handleForbidden(ForbiddenException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    /** Returns 404 (Not Found) when the requested customer is missing or the ID belongs to staff. */
    @ExceptionHandler(NotFoundException.class)
    ResponseEntity<ProblemDetail> handleNotFound(NotFoundException exception) {
        return problem(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /** Returns 500 (Internal Server Error) for database failures without exposing SQL or connection details. */
    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    ResponseEntity<ProblemDetail> handlePersistenceFailure(Exception exception) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed.");
    }
}
