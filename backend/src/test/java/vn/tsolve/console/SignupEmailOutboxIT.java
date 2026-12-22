package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.config.OutboxOnlyConfiguration;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupEmailOutboxIT {
    private static final String EMAIL = "alice@company.test";
    private static final String IP = "192.0.2.1";
    private final String catalogUrl = PostgresTestBase.emptyDatabase("signup_email");
    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withPropertyValues(
                    "tsolve.registry.url=" + catalogUrl,
                    "tsolve.registry.username=" + PostgresTestBase.REGISTRY_USER,
                    "tsolve.registry.password=" + PostgresTestBase.REGISTRY_PASSWORD,
                    "tsolve.registry.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                    "tsolve.console.signup-token-secret=test-secret",
                    "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.example.test")
            .withBean(ThreadLocalTenantContext.class, () -> new ThreadLocalTenantContext(id -> true))
            .withBean(MxLookup.class, () -> mock(MxLookup.class))
            .withBean(SignupRateLimiter.class, () -> mock(SignupRateLimiter.class))
            .withUserConfiguration(RegistryDataSourceConfig.class, ConsoleConfig.class, SignupCodeConfig.class);

    @Test
    void queuesEnglishCodeInRealOutboxWithoutWorkspace_AC_003_1() {
        String jobsUrl = PostgresTestBase.emptyDatabase("signup_jobs");
        runner.withUserConfiguration(OutboxOnlyConfiguration.class)
                .withPropertyValues(
                        "tsolve.worker.outbox-enabled=true",
                        "tsolve.worker.jdbc-url=" + jobsUrl,
                        "tsolve.worker.username=" + PostgresTestBase.REGISTRY_USER,
                        "tsolve.worker.password=" + PostgresTestBase.REGISTRY_PASSWORD)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var sent = context.getBean(SignupCodeService.class).request(EMAIL, IP);

                    assertThat(committedAttempts()).containsExactly(sent.attemptId());
                    var row = database(jobsUrl)
                            .sql("select workspace_id, recipient, subject, body_text, status from email_outbox")
                            .query()
                            .singleRow();
                    assertThat(row)
                            .containsEntry("workspace_id", null)
                            .containsEntry("recipient", EMAIL)
                            .containsEntry("status", "PENDING");
                    assertThat(row.get("subject")).asString().matches("[0-9]{6} is your T-Solve verification code");
                    assertThat(row.get("body_text")).asString().contains("https://example.test/api/v1/signups/links/");
                });
    }

    @Test
    void failingQueueSeesCommittedCodeAndLeavesItIntact_AC_003_1_AC_003_4() {
        var outbox = mock(EmailOutboxService.class);
        when(outbox.queuePlatform(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            assertThat(committedAttempts()).hasSize(1);
            throw new IllegalStateException("Outbox unavailable");
        });
        runner.withBean(EmailOutboxService.class, () -> outbox).run(context -> {
            assertThat(context).hasNotFailed();
            var sent = context.getBean(SignupCodeService.class).request(EMAIL, IP);

            verify(outbox).queuePlatform(any());
            assertThat(committedAttempts()).containsExactly(sent.attemptId());
        });
    }

    private List<UUID> committedAttempts() {
        // A separate connection can only see the row once the catalog transaction commits.
        return database(catalogUrl)
                .sql("select attempt_id from signup_email_code where email = ? and state = 'SENT'")
                .param(EMAIL)
                .query(UUID.class)
                .list();
    }

    private static JdbcClient database(String url) {
        return JdbcClient.create(
                new DriverManagerDataSource(url, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD));
    }
}
