package org.example.controller;

import org.example.entity.UserEntity;
import org.example.exception.UnauthorizedException;
import org.example.exception.ValidationException;
import org.example.service.AuthService;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Reads HTTP Basic credentials and verifies them through AuthService to identify the caller. */
@Component
public class BasicAuthentication {
    private final AuthService auth;

    public BasicAuthentication(AuthService auth) {
        this.auth = auth;
    }

    public UserEntity authenticate(String authorization) {
        if (authorization == null || authorization.length() > 1024
                || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            throw new UnauthorizedException();
        }
        try {
            String credentials = new String(Base64.getDecoder().decode(authorization.substring(6)),
                    StandardCharsets.UTF_8);
            int separator = credentials.indexOf(':');
            if (separator <= 0) {
                throw new UnauthorizedException();
            }
            return auth.login(credentials.substring(0, separator), credentials.substring(separator + 1));
        } catch (IllegalArgumentException | ValidationException exception) {
            throw new UnauthorizedException();
        }
    }
}
