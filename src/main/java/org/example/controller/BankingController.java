package org.example.controller;

import org.example.controller.dto.AccountResponse;
import org.example.exception.ValidationException;
import org.example.exception.UnauthorizedException;
import org.example.exception.ForbiddenException;
import org.example.service.BankingService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.math.BigDecimal;
import java.util.List;

/**
 * Account routes integrated from Alexander's alex-2 branch. BankingService retains permissions,
 * ownership checks, validation, and transactions. User registration stays in UserController.
 */
@RestController
@RequestMapping("/api/v1")
public class BankingController {
    private final BankingService banking;
    private final BasicAuthentication authentication;

    public BankingController(BankingService banking, BasicAuthentication authentication) {
        this.banking = banking;
        this.authentication = authentication;
    }

    @PostMapping("/accounts")
    public AccountResponse applyForAccount(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return AccountResponse.from(banking.applyForAccount(authentication.authenticate(authorization)));
    }

    @PostMapping("/accounts/jointapply")
    public AccountResponse applyForJointAccount(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam String jointOwnerUsername) {
        return AccountResponse.from(banking.applyForJointAccount(
                authentication.authenticate(authorization), jointOwnerUsername));
    }

    @GetMapping("/accounts")
    public List<AccountResponse> getMyAccs(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return banking.getMyAccounts(authentication.authenticate(authorization)).stream()
                .map(AccountResponse::from).toList();
    }

    /** Preserves Alex's route: this returns owner usernames, rather than an account snapshot. */
    @GetMapping("/accounts/{accountId}")
    public List<String> getAccountOwnerUsernames(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId) {
        return banking.getAccountOwnerUsernames(authentication.authenticate(authorization), accountId);
    }

    @GetMapping("/accounts/{accountId}/details")
    public AccountResponse getAccount(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId) {
        return AccountResponse.from(banking.getAccount(authentication.authenticate(authorization), accountId));
    }

    @PatchMapping("/accounts/{accountId}/close")
    public AccountResponse closeAccount(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId) {
        return AccountResponse.from(banking.closeAccount(authentication.authenticate(authorization), accountId));
    }

    @PatchMapping("/accounts/{accountId}/deposit")
    public AccountResponse deposit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId, @RequestParam BigDecimal amount) {
        return AccountResponse.from(banking.deposit(authentication.authenticate(authorization), accountId, amount));
    }

    @PatchMapping("/accounts/{accountId}/withdraw")
    public AccountResponse withdraw(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId, @RequestParam BigDecimal amount) {
        return AccountResponse.from(banking.withdraw(authentication.authenticate(authorization), accountId, amount));
    }

    @PatchMapping("/accounts/{accountId}/transfer")
    public void transfer(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId, @RequestParam long toAccountId, @RequestParam BigDecimal amount) {
        banking.transfer(authentication.authenticate(authorization), accountId, toAccountId, amount);
    }

    @GetMapping("/customers/{customerId}/accounts")
    public List<AccountResponse> getCustAccs(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long customerId) {
        return banking.getCustomerAccounts(authentication.authenticate(authorization), customerId).stream()
                .map(AccountResponse::from).toList();
    }

    @GetMapping("/applications")
    public List<AccountResponse> getPendingApplications(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return banking.getPendingApplications(authentication.authenticate(authorization)).stream()
                .map(AccountResponse::from).toList();
    }

    @PutMapping("/applications/{accountId}")
    public AccountResponse reviewApplication(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable long accountId, @RequestParam boolean approve) {
        return AccountResponse.from(banking.reviewApplication(
                authentication.authenticate(authorization), accountId, approve));
    }

    @ExceptionHandler(UnauthorizedException.class)
    ResponseEntity<ProblemDetail> handleUnauthorized(UnauthorizedException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"bank\", charset=\"UTF-8\"")
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage()));
    }

    /** The inherited banking service reports permission and operation failures as validation errors. */
    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemDetail> handleValidation(ValidationException exception) {
        return problem(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    ResponseEntity<ProblemDetail> handleForbidden(ForbiddenException exception) {
        return problem(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    ResponseEntity<ProblemDetail> handleMalformedRequest(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "Account/customer IDs and required query parameters must be valid.");
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    ResponseEntity<ProblemDetail> handlePersistenceFailure(Exception exception) {
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed.");
    }

    private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).body(ProblemDetail.forStatusAndDetail(status, detail));
    }
}
