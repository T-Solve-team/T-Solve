package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraSyncAuditLogImplTest {

    private final TenantScope scope = mock(TenantScope.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final JiraSyncAuditLogImpl auditLog = new JiraSyncAuditLogImpl(scope, jdbc, new ObjectMapper());

    @Test
    void insertsRoleAndMappingAuditEntriesAsJson() {
        UUID accountId = UUID.randomUUID();
        UUID workspaceId = UUID.randomUUID();
        when(scope.currentWorkspaceId()).thenReturn(workspaceId);

        auditLog.recordRoleChange(accountId, Map.of("k", "v"));
        auditLog.recordMappingChange(Map.of("changed", true));

        verify(jdbc)
                .update(
                        contains("INSERT INTO audit_log_entry"),
                        eq(JiraSyncAuditLog.ACTOR),
                        eq(JiraSyncAuditLog.ACTION),
                        eq("USER"),
                        eq(accountId),
                        eq("{\"k\":\"v\"}"),
                        any(Timestamp.class));
        verify(jdbc)
                .update(
                        contains("INSERT INTO audit_log_entry"),
                        eq(JiraSyncAuditLog.ACTOR),
                        eq(JiraSyncAuditLog.ACTION),
                        eq("JIRA_MAPPING"),
                        eq(workspaceId),
                        eq("{\"changed\":true}"),
                        any(Timestamp.class));
    }

    @Test
    void rejectsNonSerializableAuditDetailsWithoutWriting() {
        assertThatThrownBy(() -> auditLog.recordRoleChange(UUID.randomUUID(), Map.of("bad", new Object())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Audit details must be JSON serializable");
        verifyNoInteractions(jdbc);
    }
}
