package org.example.config;

import org.example.service.AuthService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Supplies optional master-admin setup using YAML-resolved credentials.
 */
@Configuration
public class BankConfiguration {
    /**
     * ApplicationRunner is a Spring Boot startup task. Main.main() calls SpringApplication.run(),
     * which creates the application context and then invokes registered runners before returning.
     * This bean method creates the runner; the returned lambda is its run() implementation.
     * Spring Boot calls that lambda once per startup, which calls AuthService.ensureMasterAdmin().
     * No controller or HTTP request invokes it.
     *
     * Bootstrap is opt-in to avoid unexpected privileged-user creation. It creates an ADMIN
     * or verifies an existing ADMIN; it never promotes another role or resets an existing password.
     *
     * Spring supplies both method arguments automatically when creating this bean: AuthService
     * comes from its Service annotation, and Environment is Spring's built-in configuration reader.
     * The username/password are configuration values, not arguments supplied by a controller.
     * YAML maps MASTER_EMPLOYEE_USERNAME and MASTER_EMPLOYEE_PASSWORD from .env or the process
     * environment to the bank.bootstrap properties read below. These legacy variable names are
     * retained for compatibility; the account they configure now receives ADMIN.
     *
     * The lambda's args parameter is supplied later, when Boot runs the returned startup task.
     * It contains application command-line arguments, such as --server.port=8081 passed when
     * launching the JAR. This task reads credentials from configuration, so it does not use args.
     *
     * @param auth the AuthService bean that Spring injects; creates or verifies the master ADMIN
     *             through ensureMasterAdmin(username, password)
     * @param environment Spring's configuration reader, injected by Spring; reads the resolved
     *                    bank.bootstrap.username and bank.bootstrap.password values from YAML,
     *                    including values supplied by .env or the process environment
     * @return a startup task that Boot runs after creating the application beans
     */
    @Bean
    @ConditionalOnProperty(name = "bank.bootstrap.enabled", havingValue = "true")
    ApplicationRunner masterAdmin(AuthService auth, Environment environment) {
        return args -> auth.ensureMasterAdmin(
                environment.getRequiredProperty("bank.bootstrap.username"),
                environment.getRequiredProperty("bank.bootstrap.password"));
    }
}
