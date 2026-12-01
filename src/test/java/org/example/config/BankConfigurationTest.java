package org.example.config;

import org.example.service.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class BankConfigurationTest {
    @TempDir
    Path directory;

    private final AuthService auth = mock(AuthService.class);

    private ApplicationContextRunner contextRunner() throws IOException {
        var yaml = new YamlPropertySourceLoader()
                .load("applicationYaml", new ClassPathResource("application.yml"));
        return new ApplicationContextRunner()
                .withUserConfiguration(BankConfiguration.class)
                .withBean(AuthService.class, () -> auth)
                .withInitializer(context -> {
                    var sources = context.getEnvironment().getPropertySources();
                    // Keep tests independent of the developer's environment and private .env.
                    sources.remove("systemEnvironment");
                    sources.remove("systemProperties");
                    yaml.forEach(sources::addLast);
                });
    }

    @Test
    void bootstrapIsDisabledByDefaultWithoutCredentials() throws Exception {
        contextRunner().run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(org.example.util.PasswordHasher.class)
                    .doesNotHaveBean(ApplicationRunner.class);
            verifyNoInteractions(auth);
        });
    }

    @Test
    void yamlResolvesQuotedCredentialsFromDotEnv() throws Exception {
        Path file = directory.resolve(".env");
        Files.writeString(file, """
                BANK_BOOTSTRAP_ENABLED=true
                MASTER_EMPLOYEE_USERNAME='local.employee'
                MASTER_EMPLOYEE_PASSWORD="local=password"
                """);

        contextRunner().withInitializer(context -> context.getEnvironment().getPropertySources()
                .addLast(new MapPropertySource("localDotEnv", new HashMap<>(DotEnv.load(file)))))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ApplicationRunner.class);
                    context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                    verify(auth).ensureMasterEmployee("local.employee", "local=password");
                });
    }

    @Test
    void processEnvironmentOverridesDotEnvThroughYaml() throws Exception {
        contextRunner().withInitializer(context -> {
            var sources = context.getEnvironment().getPropertySources();
            sources.addLast(new MapPropertySource("localDotEnv", Map.of(
                    "BANK_BOOTSTRAP_ENABLED", "false",
                    "MASTER_EMPLOYEE_USERNAME", "local.employee",
                    "MASTER_EMPLOYEE_PASSWORD", "local-password")));
            sources.addFirst(new SystemEnvironmentPropertySource("testEnvironment", Map.of(
                    "BANK_BOOTSTRAP_ENABLED", "true",
                    "MASTER_EMPLOYEE_USERNAME", "environment.employee",
                    "MASTER_EMPLOYEE_PASSWORD", "environment-password")));
        }).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(ApplicationRunner.class);
            context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
            verify(auth).ensureMasterEmployee("environment.employee", "environment-password");
        });
    }

    @Test
    void bootstrapAcceptsSpringPropertyOverrides() throws Exception {
        contextRunner().withPropertyValues(
                "bank.bootstrap.enabled=true",
                "bank.bootstrap.username=configured.employee",
                "bank.bootstrap.password=configured-password")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ApplicationRunner.class);
                    context.getBean(ApplicationRunner.class).run(new DefaultApplicationArguments());
                    verify(auth).ensureMasterEmployee("configured.employee", "configured-password");
                });
    }
}
