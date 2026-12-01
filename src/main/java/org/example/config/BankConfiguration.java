package org.example.config;

import org.example.service.AuthService;
import org.example.util.PasswordHasher;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Supplies password hashing and optional first-employee setup; Spring Boot configures the datasource from YAML.
 */
@Configuration
public class BankConfiguration {
    @Bean
    PasswordHasher passwordHasher() {
        return new PasswordHasher();
    }

    /**
     * Bootstrap is opt-in to avoid unexpected user creation. It creates or verifies the employee
     * using YAML-resolved credentials; it never grants ADMIN or resets an existing password.
     */
    @Bean
    @ConditionalOnProperty(name = "bank.bootstrap.enabled", havingValue = "true")
    ApplicationRunner masterEmployee(AuthService auth, Environment environment) {
        return args -> auth.ensureMasterEmployee(
                environment.getRequiredProperty("bank.bootstrap.username"),
                environment.getRequiredProperty("bank.bootstrap.password"));
    }
}
