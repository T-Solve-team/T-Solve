package vn.tsolve.console.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;

class OperatorAuditEntryRepositoryTest {

    private static final Instant AT = Instant.parse("2026-12-15T03:00:00Z");

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    private final OperatorAuditEntryRepository repository = new OperatorAuditEntryRepository(jdbc);

    @Test
    void appendsEveryColumnAndNeverUpdates_AC_010_2() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        UUID target = UUID.randomUUID();

        repository.append(entry(AuditTargetType.WORKSPACE, target));
        repository.append(entry(null, null));

        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(2)).sql(sql.capture());
        assertThat(sql.getAllValues()).allMatch(text -> text.startsWith("INSERT INTO operator_audit_entry"));
        verify(statement).param("targetType", "WORKSPACE");
        verify(statement, times(2)).param("at", Timestamp.from(AT));
        verify(statement, times(2)).update();
    }

    @Test
    @SuppressWarnings("unchecked")
    void findsNewestFirstWithEveryFilterAndMapsTheRow_AC_010_4() throws Exception {
        when(jdbc.sql(anyString())).thenReturn(statement);
        JdbcClient.MappedQuerySpec<OperatorAuditEntry> rows = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(any(RowMapper.class))).thenReturn(rows);
        when(rows.list()).thenReturn(List.of());
        UUID target = UUID.randomUUID();
        var query = new OperatorAuditQuery(
                "suspend", "ops-script:me", AuditTargetType.WORKSPACE, target, AT.minusSeconds(60), AT);

        repository.find(query, 50, 50);

        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).sql(sql.capture());
        assertThat(sql.getValue())
                .contains("action = :action", "actor = :actor", "target_type = :targetType AND target_id = :targetId")
                .contains("at >= :from", "at < :to")
                .endsWith("ORDER BY at DESC, operator_audit_entry_id DESC LIMIT :limit OFFSET :offset");
        var params = ArgumentCaptor.forClass(Map.class);
        verify(statement).params(params.capture());
        assertThat(params.getValue())
                .containsEntry("targetType", "WORKSPACE")
                .containsEntry("targetId", target)
                .containsEntry("limit", 50)
                .containsEntry("offset", 50L);

        var mapper = ArgumentCaptor.forClass(RowMapper.class);
        verify(statement).query(mapper.capture());
        OperatorAuditEntry withTarget = (OperatorAuditEntry) mapper.getValue().mapRow(row("WORKSPACE", true), 0);
        OperatorAuditEntry without = (OperatorAuditEntry) mapper.getValue().mapRow(row(null, null), 1);
        assertThat(withTarget.targetType()).isEqualTo(AuditTargetType.WORKSPACE);
        assertThat(withTarget.shareReason()).isTrue();
        assertThat(withTarget.at()).isEqualTo(AT);
        assertThat(without.targetType()).isNull();
        assertThat(without.shareReason()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void countsWithoutAWhereClauseWhenNothingFilters_AC_010_4() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        JdbcClient.MappedQuerySpec<Long> total = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(Long.class)).thenReturn(total);
        when(total.single()).thenReturn(7L);

        long count = repository.count(new OperatorAuditQuery(null, null, null, null, null, null));

        assertThat(count).isEqualTo(7);
        verify(jdbc).sql("SELECT count(*) FROM operator_audit_entry");
        verify(statement).params(anyMap());
    }

    private static OperatorAuditEntry entry(AuditTargetType type, UUID target) {
        return new OperatorAuditEntry(
                null,
                AT,
                "ops-script:me",
                "suspend",
                type,
                target,
                null,
                "bluefin",
                null,
                null,
                null,
                null,
                "DONE",
                null);
    }

    private static ResultSet row(String targetType, Boolean shareReason) throws Exception {
        ResultSet row = mock(ResultSet.class);
        when(row.getObject("operator_audit_entry_id", UUID.class)).thenReturn(UUID.randomUUID());
        when(row.getTimestamp("at")).thenReturn(Timestamp.from(AT));
        when(row.getString("target_type")).thenReturn(targetType);
        when(row.getObject("share_reason")).thenReturn(shareReason);
        when(row.getString("result")).thenReturn("DONE");
        return row;
    }
}
