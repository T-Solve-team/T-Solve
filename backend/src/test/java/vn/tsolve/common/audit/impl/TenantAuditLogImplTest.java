package vn.tsolve.common.audit.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import vn.tsolve.common.tenant.TenantContext;

class TenantAuditLogImplTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("00000000-0000-4000-8000-00000000000a");

    private final TenantContext tenant = mock(TenantContext.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final TenantAuditLogImpl auditLog = new TenantAuditLogImpl(tenant, jdbc, new ObjectMapper(), manager);

    @BeforeEach
    void setUp() {
        when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE_ID);
    }

    static Stream<Arguments> detailCases() {
        return Stream.of(
                Arguments.of(null, null), Arguments.of(Map.of("reason", "restored"), "{\"reason\":\"restored\"}"));
    }

    @ParameterizedTest
    @MethodSource("detailCases")
    void recordsAuditRowInRequiresNewTransaction(Map<String, Object> detail, String expectedJson) {
        TransactionStatus status = mock(TransactionStatus.class);
        when(manager.getTransaction(any())).thenReturn(status);

        auditLog.record("WORKSPACE_RESTORED", "ops@example.test", detail);

        verify(manager)
                .getTransaction(
                        argThat(def -> def.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(jdbc)
                .update(
                        anyString(),
                        eq("ops@example.test"),
                        eq("WORKSPACE_RESTORED"),
                        eq(WORKSPACE_ID),
                        eq(expectedJson),
                        any(Timestamp.class));
        verify(manager).commit(status);
    }

    @Test
    void rejectsUnserializableDetails() {
        assertThatThrownBy(() -> auditLog.record("WORKSPACE_RESTORED", "ops@example.test", Map.of("bad", new Object())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Audit details must be JSON serializable")
                .hasCauseInstanceOf(JsonProcessingException.class);

        verifyNoInteractions(jdbc, manager);
    }
}
