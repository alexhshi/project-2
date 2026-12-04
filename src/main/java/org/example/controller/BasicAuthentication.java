package org.example.controller;

import org.example.entity.UserEntity;
import org.example.exception.UnauthorizedException;
import org.example.exception.ValidationException;
import org.example.service.AuthService;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Adapts HTTP Basic headers to AuthService.login() so controllers can share header parsing
 * and AuthService stays independent of HTTP. Services authorize the returned user's actions.
 *
 * Spring creates this Component and supplies it to UserController through its constructor.
 * For each request to these protected user routes, UserController calls
 * authenticate(authorization) before passing the identified user to UserService:
 * - listAllCustomerPersonalInformation(): GET /api/v1/customers
 * - getCustomerPersonalInformation(): GET /api/v1/customers/{customerId}
 * - registerEmployee(): POST /api/v1/employees
 *
 * The controller passes the request's Authorization header. This helper reads its username and
 * password, calls AuthService.login() to verify them, and returns the caller's UserEntity.
 * UserService then requires EMPLOYEE/ADMIN for reads and ADMIN for employee creation. Public customer registration
 * (POST /api/v1/customers) does not call this helper because registration does not require a login.
 */
@Component
public class BasicAuthentication {
    private final AuthService auth;

    public BasicAuthentication(AuthService auth) {
        this.auth = auth;
    }

    /**
     * Expects "Basic " followed by Base64(username:password). Credentials are verified on every
     * protected request; no login session is created. Malformed headers and failed logins become 401s.
     */
    public UserEntity authenticate(String authorization) {
        if (authorization == null || authorization.length() > 1024
                // Basic auth headers start with "Basic " before the Base64-encoded username:password; ignore case.
                || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            throw new UnauthorizedException();
        }
        try {
            // Base64 is encoding, not encryption.
            String credentials = new String(Base64.getDecoder().decode(authorization.substring(6)),
                    StandardCharsets.UTF_8);
            // Split at the first colon so passwords containing additional colons remain intact.
            int separator = credentials.indexOf(':');
            if (separator <= 0) {
                throw new UnauthorizedException();
            }
            return auth.login(credentials.substring(0, separator), credentials.substring(separator + 1));
        } catch (IllegalArgumentException | ValidationException exception) {
            // Give clients the same 401 response for decoding errors and incorrect credentials.
            throw new UnauthorizedException();
        }
    }
}
