package vn.tsolve.platform.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.common.tenant.KnownWorkspaces;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.worker.config.WebJobsConfiguration;

/**
 * Platform checks both provisioning ports for ops and Console (AC-013.15, edge 64). Only ops needs the audit port.
 */
class ProvisioningPortsCheckTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(ProvisioningPortsCheck.class);

    private final ApplicationContextRunner jobsRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(
                    ProvisioningPortsCheck.class,
                    WebJobsConfiguration.class,
                    JobRunrInvitationJobQueue.class,
                    ThreadLocalTenantContext.class)
            .withBean(KnownWorkspaces.class, () -> id -> false)
            .withBean(FirstAdminCreator.class, () -> mock(FirstAdminCreator.class));

    private final ApplicationContextRunner opsRunner = jobsRunner
            .withBean(OperatorAuditTrail.class, () -> mock(OperatorAuditTrail.class))
            .withPropertyValues("spring.profiles.active=ops");

    @ParameterizedTest(name = "AC-013.15 edge 64 ops without {0} fails to start and names it")
    @MethodSource("missingPort")
    @DisplayName(
            "AC-013.15 edge 64 the ops profile refuses to start without a FirstAdminCreator or InvitationJobQueue bean "
                    + "and names the missing port")
    void opsRefusesToStartWithoutAPortAndNamesIt_AC_013_15_edge_64(
            String missing, boolean withCreator, boolean withQueue) {
        var ops = withPorts(runner.withPropertyValues("spring.profiles.active=ops"), withCreator, withQueue, true);

        ops.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining(missing);
        });
    }

    static Stream<Arguments> missingPort() {
        return Stream.of(
                Arguments.of("FirstAdminCreator", false, true), Arguments.of("InvitationJobQueue", true, false));
    }

    @ParameterizedTest
    @MethodSource("missingPort")
    void missingConsolePortNamesIt_AC_013_15(String missing, boolean withCreator, boolean withQueue) {
        withPorts(runner.withPropertyValues("spring.profiles.active=console"), withCreator, withQueue, false)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining(missing);
                });
    }

    @Test
    void consoleQueuesInvitationsWithoutWorkerOrOpsAudit_AC_013_15_AC_013_17() {
        jobsRunner
                .withPropertyValues(
                        "spring.profiles.active=console", "tsolve.worker.jdbc-url=jdbc:postgresql://127.0.0.1:1/unused")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(InvitationJobQueue.class)).isInstanceOf(JobRunrInvitationJobQueue.class);
                    assertThat(context.getEnvironment().getProperty("tsolve.worker.enabled"))
                            .isEqualTo("false");
                });
    }

    @Test
    @DisplayName("AC-013.15 the ops profile starts when all ports have a bean")
    void opsStartsWithAllPorts_AC_013_15() {
        withPorts(runner.withPropertyValues("spring.profiles.active=ops"), true, true, true)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("AC-013.31 the ops profile refuses to start without an OperatorAuditTrail bean and names it")
    void opsRefusesToStartWithoutOperatorAuditTrailAndNamesIt_AC_013_31() {
        withPorts(runner.withPropertyValues("spring.profiles.active=ops"), true, true, false)
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("OperatorAuditTrail");
                });
    }

    @Test
    @DisplayName("AC-013.31 a process that is not the ops profile starts without an OperatorAuditTrail bean")
    void nonOpsProfileStartsWithoutOperatorAuditTrail_AC_013_31() {
        withPorts(runner, true, true, false).run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest(name = "AC-013.15 edge 64 default profile with creator={0}, queue={1} starts")
    @MethodSource("anyPorts")
    @DisplayName("AC-013.15 the Workspace web process starts without the provisioning ports")
    void defaultProfileIsNotChecked_AC_013_15(boolean withCreator, boolean withQueue) {
        withPorts(runner, withCreator, withQueue, false)
                .run(context -> assertThat(context).hasNotFailed());
    }

    static Stream<Arguments> anyPorts() {
        return Stream.of(Arguments.of(false, false), Arguments.of(true, false), Arguments.of(false, true));
    }

    @Test
    @DisplayName("AC-013.15 edge 64 the ops profile with a Jobs URL starts with JobRunrInvitationJobQueue as its "
            + "InvitationJobQueue")
    void opsProfileWithJobsUrlStartsWithJobRunrInvitationJobQueue_AC_013_15_edge_64() {
        opsRunner
                .withPropertyValues("tsolve.worker.jdbc-url=jdbc:postgresql://127.0.0.1:1/unused")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(InvitationJobQueue.class)).isInstanceOf(JobRunrInvitationJobQueue.class);
                    assertThat(context.getEnvironment().getProperty("tsolve.worker.enabled"))
                            .isEqualTo("false");
                });
    }

    @Test
    @DisplayName(
            "AC-013.15 edge 64 the ops profile with web jobs turned off refuses to start and names InvitationJobQueue")
    void opsProfileWithWebJobsOffRefusesToStart_AC_013_15_edge_64() {
        opsRunner
                .withPropertyValues(
                        "tsolve.worker.jdbc-url=jdbc:postgresql://127.0.0.1:1/unused",
                        "tsolve.worker.web-jobs-enabled=false")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("InvitationJobQueue");
                });
    }

    @Test
    @DisplayName("AC-013.15 edge 64 the ops profile without a Jobs URL refuses to start and names JOBS_DB_URL")
    void opsProfileWithoutJobsUrlRefusesToStart_AC_013_15_edge_64() {
        opsRunner.withPropertyValues("tsolve.worker.jdbc-url=").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("JOBS_DB_URL");
        });
    }

    private static ApplicationContextRunner withPorts(
            ApplicationContextRunner base, boolean withCreator, boolean withQueue, boolean withTrail) {
        ApplicationContextRunner configured = base;
        if (withCreator) {
            configured = configured.withBean(FirstAdminCreator.class, () -> mock(FirstAdminCreator.class));
        }
        if (withQueue) {
            configured = configured.withBean(InvitationJobQueue.class, () -> mock(InvitationJobQueue.class));
        }
        if (withTrail) {
            configured = configured.withBean(OperatorAuditTrail.class, () -> mock(OperatorAuditTrail.class));
        }
        return configured;
    }
}
