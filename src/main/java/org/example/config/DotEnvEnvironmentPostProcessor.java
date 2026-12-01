package org.example.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

/** Loads the local .env file into Spring's settings before startup; process environment takes precedence. */
public class DotEnvEnvironmentPostProcessor implements EnvironmentPostProcessor {
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Path file = Path.of(".env");
        if (Files.isRegularFile(file)) {
            environment.getPropertySources().addLast(new MapPropertySource("localDotEnv",
                    new HashMap<>(DotEnv.load(file))));
        }
    }
}
