package org.example.config;

import org.example.service.AuthService;
import org.example.util.PasswordHasher;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Registers password hashing and bootstraps the first employee using application.yml settings. */
@Configuration
public class BankConfiguration {
    @Bean
    PasswordHasher passwordHasher() {
        return new PasswordHasher();
    }

    /** Explicit opt-in prevents application startup from creating users unexpectedly. */
    @Bean
    @ConditionalOnProperty(name = "bank.bootstrap.enabled", havingValue = "true")
    ApplicationRunner masterEmployee(AuthService auth, Environment environment) {
        return args -> auth.ensureMasterEmployee(
                environment.getRequiredProperty("bank.bootstrap.username"),
                environment.getRequiredProperty("bank.bootstrap.password"));
    }
}
