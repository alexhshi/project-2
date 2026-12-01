package org.example.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

/**
 * Registered through META-INF/spring.factories so .env values can resolve YAML placeholders before
 * beans are created. The file is optional when deployments supply settings through their environment.
 */
public class DotEnvEnvironmentPostProcessor implements EnvironmentPostProcessor {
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
