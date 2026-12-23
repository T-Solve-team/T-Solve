package vn.tsolve.notification.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.notification.config.NotificationRetentionProperties;
import vn.tsolve.notification.service.NotificationRetentionService;
import vn.tsolve.notification.service.NotificationSignalService;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

@ExtendWith(OutputCaptureExtension.class)
class NotificationRetentionJobHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final WorkerTenantService tenants = mock(WorkerTenantService.class);
    private final TenantExecutionService execution = mock(TenantExecutionService.class);
    private final NotificationRetentionService retention = mock(NotificationRetentionService.class);
    private final NotificationSignalService signals = mock(NotificationSignalService.class);

    private NotificationRetentionJobHandler handler(String days) {
        return new NotificationRetentionJobHandler(
                tenants, execution, retention, signals, new NotificationRetentionProperties(days), CLOCK);
    }

    @ParameterizedTest
    @MethodSource("cutoffCases")
    void AC_006_1_deletesOldRowsAndSignalsUnreadOwnersAfterEachTenantRun(String days, Instant expectedCutoff) {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var firstOwners = Set.of(UUID.randomUUID());
        var secondOwners = Set.of(UUID.randomUUID());
        when(tenants.activeWorkspaceIds()).thenReturn(new LinkedHashSet<>(List.of(first, second)));
        doAnswer(call -> {
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(execution)
                .runInTenant(any(UUID.class), any(Runnable.class));
        when(retention.deleteCreatedBefore(expectedCutoff)).thenReturn(firstOwners, secondOwners);

        handler(days).run(new NotificationRetentionRequest());

        var order = inOrder(execution, retention, signals);
        order.verify(execution).runInTenant(eq(first), any(Runnable.class));
        order.verify(retention).deleteCreatedBefore(expectedCutoff);
        order.verify(signals).signal(first, firstOwners);
        order.verify(execution).runInTenant(eq(second), any(Runnable.class));
        order.verify(retention).deleteCreatedBefore(expectedCutoff);
        order.verify(signals).signal(second, secondOwners);
    }

    private static Stream<Arguments> cutoffCases() {
        return Stream.of(
                Arguments.of("90", NOW.minus(Duration.ofDays(90))),
                Arguments.of(String.valueOf(Integer.MAX_VALUE), Instant.EPOCH));
    }

    @Test
    void AC_006_3_logsWorkspaceFailureWithoutMessageAndContinuesToRemainingWorkspaces(CapturedOutput output) {
        var first = UUID.randomUUID();
        var failing = UUID.randomUUID();
        var third = UUID.randomUUID();
        var firstOwners = Set.of(UUID.randomUUID());
        var thirdOwners = Set.of(UUID.randomUUID());
        when(tenants.activeWorkspaceIds()).thenReturn(new LinkedHashSet<>(List.of(first, failing, third)));
        doAnswer(call -> {
                    UUID ws = call.getArgument(0);
                    if (ws.equals(failing)) {
                        throw new IllegalStateException("secret db value");
                    }
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(execution)
                .runInTenant(any(UUID.class), any(Runnable.class));
        when(retention.deleteCreatedBefore(NOW.minus(Duration.ofDays(90)))).thenReturn(firstOwners, thirdOwners);

        handler("90").run(new NotificationRetentionRequest());

        verify(signals).signal(first, firstOwners);
        verify(signals, never()).signal(eq(failing), any());
        verify(signals).signal(third, thirdOwners);
        assertThat(output.getAll())
                .contains("Notification retention failed in Workspace " + failing + " (IllegalStateException)")
                .doesNotContain("secret db value");
    }
}
