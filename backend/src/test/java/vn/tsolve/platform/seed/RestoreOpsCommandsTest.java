package vn.tsolve.platform.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.platform.tenantdb.TenantMigrator;

class RestoreOpsCommandsTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID OTHER_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String SNAPSHOT_TIME = "2026-12-20T09:00:00+07:00";

    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final TenantMigrator migrator = mock(TenantMigrator.class);
    private final TenantContext tenant = new ThreadLocalTenantContext(WORKSPACE_ID::equals);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TenantAuditLog auditLog = mock(TenantAuditLog.class);
    private final RestoreOpsCommands commands = new RestoreOpsCommands(registry, migrator, tenant, jdbc, auditLog);

    @Test
    void preflightReturnsSuspendedTarget_AC_017_3() {
        when(registry.findAllConnections())
                .thenReturn(List.of(
                        row(OTHER_ID, "other", WorkspaceStatus.ACTIVE),
                        row(WORKSPACE_ID, "acme", WorkspaceStatus.SUSPENDED)));

        RestoreOpsCommands.Target target = commands.preflight(" ACME ");

        assertThat(target).isEqualTo(new RestoreOpsCommands.Target(WORKSPACE_ID, "db_acme", "user_acme"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedPreflightStates")
    void preflightRefusesUnknownOrActiveWorkspace_AC_017_3(
            String label, List<WorkspaceDatabase> rows, String expectedRule) {
        when(registry.findAllConnections()).thenReturn(rows);

        assertThatThrownBy(() -> commands.preflight("acme"))
                .isInstanceOfSatisfying(WorkspaceRuleException.class, refusal -> {
                    assertThat(refusal.getCode()).isNull();
                    assertThat(refusal.getField()).isEqualTo("siteName");
                    assertThat(refusal.getRule()).isEqualTo(expectedRule);
                });
    }

    static Stream<Arguments> refusedPreflightStates() {
        return Stream.of(
                arguments("unknown site", List.of(), "There is no Workspace with that site name."),
                arguments(
                        "active Workspace",
                        List.of(row(WORKSPACE_ID, "acme", WorkspaceStatus.ACTIVE)),
                        "The Workspace is Active: suspend it first."));
    }

    @Test
    void finishMigratesChecksIdentityAndRecordsAuditLog_AC_017_1_AC_017_4_AC_017_5() {
        when(registry.findAllConnections()).thenReturn(List.of(row(WORKSPACE_ID, "acme", WorkspaceStatus.SUSPENDED)));
        AtomicReference<Optional<UUID>> boundDuringCheck = new AtomicReference<>();
        AtomicReference<Optional<UUID>> boundDuringAudit = new AtomicReference<>();
        when(jdbc.queryForObject("SELECT tenant_id FROM tenant_identity", UUID.class))
                .thenAnswer(invocation -> {
                    boundDuringCheck.set(tenant.currentWorkspaceId());
                    return WORKSPACE_ID;
                });
        doAnswer(invocation -> {
                    boundDuringAudit.set(tenant.currentWorkspaceId());
                    return null;
                })
                .when(auditLog)
                .record(anyString(), anyString(), anyMap());

        commands.finish("acme", SNAPSHOT_TIME, "  TICKET-42  ", "ops-script:hieu");

        InOrder order = inOrder(migrator, jdbc, auditLog);
        order.verify(migrator).apply("db_acme");
        order.verify(jdbc).queryForObject("SELECT tenant_id FROM tenant_identity", UUID.class);
        order.verify(auditLog)
                .record(
                        "WORKSPACE_RESTORED",
                        "ops-script:hieu",
                        Map.of("snapshotTime", "2026-12-20T02:00:00Z", "consentRef", "TICKET-42"));
        assertThat(boundDuringCheck.get()).contains(WORKSPACE_ID);
        assertThat(boundDuringAudit.get()).contains(WORKSPACE_ID);
        assertThat(tenant.currentWorkspaceId()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFinishInputs")
    void finishRefusesInvalidInputBeforeRunningSteps_AC_017_3(
            String label,
            String snapshotTime,
            String consentRef,
            List<WorkspaceDatabase> rows,
            String expectedField,
            String expectedRule) {
        when(registry.findAllConnections()).thenReturn(rows);

        assertThatThrownBy(() -> commands.finish("acme", snapshotTime, consentRef, "ops-script:hieu"))
                .isInstanceOfSatisfying(WorkspaceRuleException.class, refusal -> {
                    assertThat(refusal.getCode()).isNull();
                    assertThat(refusal.getField()).isEqualTo(expectedField);
                    assertThat(refusal.getRule()).isEqualTo(expectedRule);
                });
        verifyNoInteractions(migrator, jdbc, auditLog);
    }

    static Stream<Arguments> invalidFinishInputs() {
        List<WorkspaceDatabase> suspended = List.of(row(WORKSPACE_ID, "acme", WorkspaceStatus.SUSPENDED));
        List<WorkspaceDatabase> active = List.of(row(WORKSPACE_ID, "acme", WorkspaceStatus.ACTIVE));
        return Stream.of(
                arguments(
                        "null consentRef",
                        SNAPSHOT_TIME,
                        null,
                        suspended,
                        "consentRef",
                        "The consent reference is required."),
                arguments(
                        "blank consentRef",
                        SNAPSHOT_TIME,
                        "  ",
                        suspended,
                        "consentRef",
                        "The consent reference is required."),
                arguments(
                        "null snapshotTime",
                        null,
                        "TICKET-1",
                        suspended,
                        "snapshotTime",
                        "The snapshot time is not a date and time with an offset."),
                arguments(
                        "snapshotTime without offset",
                        "2026-12-20T09:00:00",
                        "TICKET-1",
                        suspended,
                        "snapshotTime",
                        "The snapshot time is not a date and time with an offset."),
                arguments(
                        "reactivated before finish",
                        SNAPSHOT_TIME,
                        "TICKET-1",
                        active,
                        "siteName",
                        "The Workspace is Active: suspend it first."));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("stepFailures")
    void finishWrapsStepAndAuditFailuresInRestoreFailedException_AC_017_4_AC_017_5(
            String label, FailureStub stubFailure, String expectedMessage) {
        when(registry.findAllConnections()).thenReturn(List.of(row(WORKSPACE_ID, "acme", WorkspaceStatus.SUSPENDED)));
        stubFailure.apply(migrator, jdbc, auditLog);

        assertThatThrownBy(() -> commands.finish("acme", SNAPSHOT_TIME, "TICKET-42", "ops-script:hieu"))
                .isInstanceOf(RestoreOpsCommands.RestoreFailedException.class)
                .hasMessage(expectedMessage)
                .hasCauseInstanceOf(RuntimeException.class);
        assertThat(tenant.currentWorkspaceId()).isEmpty();
    }

    static Stream<Arguments> stepFailures() {
        return Stream.of(
                arguments(
                        "tenant changelog failure",
                        (FailureStub) (mig, j, audit) ->
                                when(mig.apply("db_acme")).thenThrow(new IllegalStateException("liquibase failed")),
                        "The restore failed at step: tenant changelog."),
                arguments(
                        "tenant_identity mismatch",
                        (FailureStub) (mig, j, audit) -> when(j.queryForObject(
                                        "SELECT tenant_id FROM tenant_identity", UUID.class))
                                .thenReturn(OTHER_ID),
                        "The restore failed at step: tenant_identity check."),
                arguments(
                        "audit log write failure",
                        (FailureStub) (mig, j, audit) -> {
                            when(j.queryForObject("SELECT tenant_id FROM tenant_identity", UUID.class))
                                    .thenReturn(WORKSPACE_ID);
                            doThrow(new IllegalStateException("audit failed"))
                                    .when(audit)
                                    .record(any(), any(), any());
                        },
                        "The restore is done but not recorded in the Workspace's Audit Log. Do not reactivate the "
                                + "Workspace: go back first, as the runbook says, then run the restore again."));
    }

    @FunctionalInterface
    private interface FailureStub {
        void apply(TenantMigrator migrator, JdbcTemplate jdbc, TenantAuditLog auditLog);
    }

    private static WorkspaceDatabase row(UUID id, String site, WorkspaceStatus status) {
        return new WorkspaceDatabase(id, site, status, "db_" + site, "user_" + site, "enc");
    }
}
