package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

/** Which database user the real configuration files pick, with and without the {@code dev} profile. */
class LocalDatabaseUsersTest {

    @Test
    @DisplayName(
            "AC-001.26 AC-001.32 without dev the datasource connects as DB_USER and Liquibase runs as the owner role")
    void runsAsRuntimeUserAndMigratesAsOwnerWithoutDev_AC_001_32() {
        runner("").run(context -> {
            Environment environment = context.getEnvironment();
            assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("fake-runtime-user");
            assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("fake-runtime-pw");
            assertThat(environment.getProperty("spring.liquibase.user")).isEqualTo("fake-owner-user");
            assertThat(environment.getProperty("spring.liquibase.password")).isEqualTo("fake-owner-pw");
        });
    }

    @Test
    @DisplayName("AC-001.32 only the dev profile connects the datasource as the owner role")
    void onlyDevConnectsAsOwner_AC_001_32() {
        runner("dev").run(context -> {
            Environment environment = context.getEnvironment();
            assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("fake-owner-user");
            assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("fake-owner-pw");
            assertThat(environment.getProperty("spring.datasource.url")).endsWith("/fake-db");
            assertThat(environment.getProperty("spring.liquibase.user")).isEqualTo("fake-owner-user");
        });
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
