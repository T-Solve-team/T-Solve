package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

/** Which database user the real configuration files pick, with and without the {@code dev} profile. */
class LocalDatabaseUsersTest {

    @ParameterizedTest(name = "profile [{0}] connects datasource as {1}")
    @MethodSource("profiles")
    @DisplayName(
            "AC-001.26 AC-001.32 only the dev profile connects the datasource as the owner role; Liquibase always runs "
                    + "as owner")
    void selectsRuntimeOrOwnerUserByProfile_AC_001_26_AC_001_32(
            String profiles, String expectedUser, String expectedPassword) {
        runner(profiles).run(context -> {
            Environment environment = context.getEnvironment();
            assertThat(environment.getProperty("spring.datasource.username")).isEqualTo(expectedUser);
            assertThat(environment.getProperty("spring.datasource.password")).isEqualTo(expectedPassword);
            assertThat(environment.getProperty("spring.datasource.url")).endsWith("/fake-db");
            assertThat(environment.getProperty("spring.liquibase.user")).isEqualTo("fake-owner-user");
            assertThat(environment.getProperty("spring.liquibase.password")).isEqualTo("fake-owner-pw");
        });
    }

    static Stream<Arguments> profiles() {
        return Stream.of(
                arguments("", "fake-runtime-user", "fake-runtime-pw"),
                arguments("dev", "fake-owner-user", "fake-owner-pw"));
    }

    /** The test values outrank a developer's imported {@code .env}, so the result is the same locally and in CI. */
    private static ApplicationContextRunner runner(String profiles) {
        return new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues(
                        "spring.profiles.active=" + profiles,
                        "DB_HOST=fake-host",
                        "DB_PORT=5432",
                        "DB_NAME=fake-db",
                        "DB_USER=fake-runtime-user",
                        "DB_PASSWORD=fake-runtime-pw",
                        "DB_MIGRATION_USER=fake-owner-user",
                        "DB_MIGRATION_PASSWORD=fake-owner-pw");
    }
}
