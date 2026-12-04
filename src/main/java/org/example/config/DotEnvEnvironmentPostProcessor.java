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
 * EnvironmentPostProcessor is a Spring Boot interface for adding or changing configuration during
 * startup. It requires this class to provide the postProcessEnvironment(...) method.
 * We registered this class in src/main/resources/META-INF/spring.factories so Boot can discover it.
 *
 * The registration tells Boot which class to find; the interface tells Boot which method to call.
 * Implementing the interface alone does not register the class. Our code does not call the method
 * itself, and this class does not need a Component or Bean annotation.
 *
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
     * @param environment the ConfigurableEnvironment supplied by Boot during startup. The normal
     *                    Environment interface lets us read settings with getProperty(...).
     *                    ConfigurableEnvironment extends Environment, so it can also add, remove,
     *                    or reorder the sources those settings come from. Here, getPropertySources()
     *                    lets us add the .env values as a source. Other classes can then read them
     *                    through Environment, and YAML placeholders can use them too.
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
