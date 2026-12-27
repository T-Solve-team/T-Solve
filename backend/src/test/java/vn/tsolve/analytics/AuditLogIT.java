package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.mapper.AuditEntryMapperImpl;
import vn.tsolve.analytics.service.AuditLogService;
import vn.tsolve.analytics.service.impl.AuditLogServiceImpl;
import vn.tsolve.common.audit.AuditAction;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AuditLogServiceImpl.class, AuditEntryMapperImpl.class})
class AuditLogIT {
    private static final String RESTORE_DETAILS =
            "{\"snapshotTime\":\"2026-12-20T02:00:00Z\",\"consentRef\":\"TICKET-42\"}";

    @ServiceConnection
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        DB.start();
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AuditLogService service;

    @Test
    void mapsContractFields_AC_003_1() {
        UUID id = insert("pm@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        AuditEntryResponse row = service.findEntries(null, null, null, null, 0, 20, List.of())
                .getContent()
                .getFirst();
        assertThat(row.id()).isEqualTo(id);
        assertThat(row.createdAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(row.actor()).isEqualTo("pm@example.test");
        assertThat(row.action()).isEqualTo(AuditAction.APPROVE);
        assertThat(row.resourceType()).isEqualTo("TICKET");
        assertThat(row.resourceId()).isEqualTo(id);
        assertThat(row.summary()).isNull();
    }

    @Test
    void showsSnapshotTimeAndConsentReferenceOfARestore_AC_003_9_BUG_560() {
        assertThat(insertAndReadSummary("WORKSPACE_RESTORED", "WORKSPACE", RESTORE_DETAILS))
                .isEqualTo("Snapshot: 2026-12-20T02:00:00Z. Consent reference: TICKET-42.");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "{\"snapshotTime\":\"2026-12-20T02:00:00Z\"}",
                "{\"consentRef\":\"TICKET-42\"}",
                "{\"snapshotTime\":\"2026-12-20T02:00:00Z\",\"consentRef\":\"   \"}",
                "{\"snapshotTime\":\"   \",\"consentRef\":\"TICKET-42\"}"
            })
    void omitsSummaryForMissingOrBlankRestoreDetails_AC_003_9(String details) {
        assertThat(insertAndReadSummary("WORKSPACE_RESTORED", "WORKSPACE", details))
                .isNull();
    }

    @Test
    void omitsSummaryForApprovalWithRestoreDetails_AC_003_9() {
        assertThat(insertAndReadSummary("APPROVE", "TICKET", RESTORE_DETAILS)).isNull();
    }

    @Test
    void showsTheIssueAndBothStatusesOfAChangeOnMyTickets_AC_024_11() {
        assertThat(insertAndReadSummary(
                        "ISSUE_STATUS_CHANGE",
                        "PROJECT",
                        "{\"issueKey\":\"SUP-7\",\"from\":\"Doing\",\"to\":\"Closed\"}"))
                .isEqualTo("SUP-7: Doing to Closed.");
    }

    @Test
    void matchesActorLiterallyAndIgnoresBlank_AC_003_3() {
        UUID literal = insert("PM%_\\name@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        insert("pmXXname@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        assertThat(service.findEntries("  pm%_\\NAME  ", null, null, null, 0, 20, List.of()))
                .extracting(AuditEntryResponse::id)
                .containsExactly(literal);
        assertThat(service.findEntries("%", null, null, null, 0, 20, List.of())).hasSize(1);
        assertThat(service.findEntries("_", null, null, null, 0, 20, List.of())).hasSize(1);
        assertThat(service.findEntries("   ", null, null, null, 0, 20, List.of()))
                .hasSize(2);
    }

    @Test
    void filtersExactAction_AC_003_4() {
        UUID match = insert("pm@example.test", "REJECT", "2026-01-01T00:00:00Z");
        insert("pm@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        assertThat(service.findEntries(null, "REJECT", null, null, 0, 20, List.of()))
                .extracting(AuditEntryResponse::id)
                .containsExactly(match);
    }

    @Test
    void includesWholeVietnamDayAndCombinesFilters_AC_003_5() {
        UUID start = insert("pm@example.test", "IMPORT", "2026-01-01T17:00:00Z");
        UUID end = insert("pm@example.test", "IMPORT", "2026-01-02T16:59:59.999Z");
        insert("pm@example.test", "IMPORT", "2026-01-02T17:00:00Z");
        insert("pm@example.test", "IMPORT", "2026-01-01T16:59:59.999Z");
        insert("other@example.test", "IMPORT", "2026-01-02T00:00:00Z");
        insert("pm@example.test", "APPROVE", "2026-01-02T00:00:00Z");
        assertThat(service.findEntries("PM@", "IMPORT", "2026-01-02", "2026-01-02", 0, 20, List.of()))
                .extracting(AuditEntryResponse::id)
                .containsExactly(end, start);
    }

    @Test
    void ordersEqualTimestampsAcrossPages_AC_003_2() {
        UUID high = new UUID(0, 2);
        UUID low = new UUID(0, 1);
        insert(high, "pm@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        insert(low, "pm@example.test", "APPROVE", "2026-01-01T00:00:00Z");
        assertThat(service.findEntries(null, null, null, null, 0, 1, List.of()))
                .extracting(AuditEntryResponse::id)
                .containsExactly(low);
        assertThat(service.findEntries(null, null, null, null, 1, 1, List.of()))
                .extracting(AuditEntryResponse::id)
                .containsExactly(high);
    }

    private String insertAndReadSummary(String action, String targetType, String details) {
        jdbc.update("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                values ('admin@example.test', ?, ?, gen_random_uuid(), ?::jsonb, now())
                """, action, targetType, details);
        return service.findEntries(null, null, null, null, 0, 20, List.of())
                .getContent()
                .getFirst()
                .summary();
    }

    private UUID insert(String actor, String action, String time) {
        UUID id = UUID.randomUUID();
        insert(id, actor, action, time);
        return id;
    }

    private void insert(UUID id, String actor, String action, String time) {
        jdbc.update(
                "insert into audit_log_entry (audit_log_entry_id, actor_email, action, target_type, target_id, created_at) values (?, ?, ?, 'TICKET', ?, ?)",
                id,
                actor,
                action,
                id,
                Timestamp.from(Instant.parse(time)));
    }
}
