package org.example.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

/**
 * Loads settings from .env early enough for application.yml to use values such as ${DB_PASSWORD}.
 * Spring's Environment is the collection of configuration values available to the application.
 *
 * We added src/main/resources/META-INF/spring.factories to this project to register this class.
 * Spring Boot defines that filename and reads it automatically; it does not create the file for us.
 * Its entry names EnvironmentPostProcessor on the left and this class on the right. This registration
 * is separate from YAML: it tells Boot which class to run while preparing configuration.
 * Implementing the interface provides the postProcessEnvironment(...) method, but does not by itself
 * tell Boot to discover this class.
 *
 * Startup path: Main.main() calls SpringApplication.run(...). Boot reads the registration and calls
 * postProcessEnvironment(...) before creating application beans such as services and controllers.
 * This method calls DotEnv.load(file) to read .env from the working directory, then adds the returned
 * settings to Spring's Environment. Controllers and services do not need to call this class themselves.
 * If .env is absent, startup continues using other configuration sources. Values supplied through
 * the process environment take precedence over values in .env.
 */
public class DotEnvEnvironmentPostProcessor implements EnvironmentPostProcessor {
    /**
     * Boot passes both arguments when invoking this registered startup callback; we do not create
     * or pass them ourselves. This happens before normal bean creation, rather than through bean
     * injection like the parameters of BankConfiguration.masterAdmin(...).
     *
     * @param environment the configuration being prepared by Boot; ConfigurableEnvironment lets
     *                    this method add .env as another source of settings. Those settings are
     *                    then available through Spring's Environment and YAML placeholders.
     * @param application the SpringApplication instance running this startup, created by
     *                    SpringApplication.run(Main.class, args). The interface requires this
     *                    parameter, but this implementation only needs environment, so it is unused.
     */
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Path file = Path.of(".env");
        if (Files.isRegularFile(file)) {
            // Keep .env below process-environment and other existing property sources.
            environment.getPropertySources().addLast(new MapPropertySource("localDotEnv",
                    new HashMap<>(DotEnv.load(file))));
        }
    }
}
