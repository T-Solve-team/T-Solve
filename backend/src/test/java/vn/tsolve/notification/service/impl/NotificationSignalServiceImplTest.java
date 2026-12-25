package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.tenant.TenantContext;

@ExtendWith(OutputCaptureExtension.class)
class NotificationSignalServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();

    private final TenantContext tenant = mock(TenantContext.class);
    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final NotificationSignalServiceImpl service = new NotificationSignalServiceImpl(tenant, jdbc, transactions);

    @Test
    void AC_007_6_batchesRecipientIdsBelowThePostgresPayloadLimit() {
        Set<UUID> recipients = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            recipients.add(UUID.randomUUID());
        }
        var spec = mock(JdbcClient.StatementSpec.class);
        when(jdbc.sql("SELECT pg_notify(:channel, :payload)")).thenReturn(spec);
        when(spec.param(eq("channel"), eq(NotificationSignalServiceImpl.CHANNEL)))
                .thenReturn(spec);
        var sentPayloads = new ArrayList<String>();
        when(spec.param(eq("payload"), any())).thenAnswer(call -> {
            sentPayloads.add(call.getArgument(1));
            return spec;
        });
        doAnswer(call -> {
                    call.getArgument(0, RowCallbackHandler.class).processRow(null);
                    return null;
                })
                .when(spec)
                .query(any(RowCallbackHandler.class));
        doAnswer(call -> {
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(tenant)
                .runIn(eq(WORKSPACE), any(Runnable.class));
        var txStatus = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(txStatus);

        service.signal(WORKSPACE, recipients);

        var txDef = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions).getTransaction(txDef.capture());
        assertThat(txDef.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(transactions).commit(txStatus);
        assertThat(sentPayloads).hasSizeGreaterThan(1);
        var seen = new ArrayList<UUID>();
        for (String payload : sentPayloads) {
            // PostgreSQL rejects a NOTIFY payload of 8000 bytes or more
            assertThat(payload.getBytes(StandardCharsets.UTF_8).length).isLessThan(8000);
            for (String id : payload.split(",")) {
                seen.add(UUID.fromString(id));
            }
        }
        assertThat(seen).containsExactlyInAnyOrderElementsOf(recipients);
    }

    @Test
    void AC_007_6_sendsNothingForAnEmptyRecipientSet() {
        assertThat(NotificationSignalServiceImpl.payloads(Set.of())).isEmpty();

        service.signal(WORKSPACE, Set.of());

        verifyNoInteractions(tenant, jdbc, transactions);
    }

    @Test
    void AC_007_6_logsSafeWarningWithoutIdsOrMessageWhenSignalFails(CapturedOutput output) {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        doThrow(new IllegalStateException("secret " + first)).when(tenant).runIn(eq(WORKSPACE), any(Runnable.class));

        service.signal(WORKSPACE, List.of(first, second));

        assertThat(output.getAll())
                .contains("Notification change signal failed (IllegalStateException), recipient count 2")
                .doesNotContain("secret", first.toString(), second.toString(), WORKSPACE.toString());
        verifyNoInteractions(jdbc, transactions);
    }
}
