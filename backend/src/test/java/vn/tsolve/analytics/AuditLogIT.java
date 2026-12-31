package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.analytics.dto.AuditEntryResponse;
import vn.tsolve.analytics.mapper.AuditEntryMapperImpl;
import vn.tsolve.analytics.repository.AuditTargetNameRepository;
import vn.tsolve.analytics.service.AuditLogService;
import vn.tsolve.analytics.service.impl.AuditLogServiceImpl;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TwoWorkspaceDatabases;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AuditLogServiceImpl.class, AuditEntryMapperImpl.class, AuditTargetNameRepository.class})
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
    void mapsContractFields_AC_003_1_BUG_821() {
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
        assertThat(row.resourceName()).isNull();
        assertThat(row.summary()).isNull();
    }

    @Test
    void readsCurrentNamesIncludingSoftDeletedDocuments_AC_003_1_AC_003_10_BUG_821() {
        UUID department = UUID.randomUUID();
        UUID project = UUID.randomUUID();
        UUID space = UUID.randomUUID();
        UUID workspace = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID ticket = UUID.randomUUID();
        UUID folder = UUID.randomUUID();
        UUID document = UUID.randomUUID();
        Long departmentId = jdbc.queryForObject(
                "insert into department (public_id, name) values (?, 'Operations') returning department_id",
                Long.class,
                department);
        jdbc.update(
                "insert into project (public_id, department_id, jira_project_key) values (?, ?, 'SUP')",
                project,
                departmentId);
        jdbc.update("""
                insert into ticket (ticket_id, source_ticket_id, project_id, source, status, title,
                    root_cause, resolution_steps)
                values (?, 'SUP-42', ?, 'MANUAL', 'PUBLISHED', 'Title', 'Cause', 'Fix')
                """, ticket, project);
        jdbc.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, 'lan@example.test', 'Lan Tran', 'ACTIVE', now())
                """, user);
        Long spaceId = jdbc.queryForObject(
                "insert into space (public_id, department_id, name) values (?, ?, 'Support') returning space_id",
                Long.class,
                space,
                departmentId);
        jdbc.update("""
                insert into folder (folder_id, space_id, name, level, created_by, created_at, updated_at)
                values (?, ?, 'Guides', 1, ?, now(), now())
                """, folder, spaceId, user);
        jdbc.update("""
                insert into wiki_document (wiki_document_id, space_id, title, visibility, status, content, file_key,
                    file_name, file_size, content_type, word_count, index_status, owner_id,
                    deleted_at, created_at, updated_at)
                values (?, ?, 'On call', 'DEPARTMENT', 'DELETED', 'Body', 'key', 'guide.txt', 4, 'text/plain',
                    1, 'PENDING', ?, now(), now(), now())
                """, document, spaceId, user);
        jdbc.update("""
                insert into workspace (workspace_id, company_name, sign_in_provider) values (?, 'Example', 'GOOGLE')
                """, workspace);

        record Target(String type, UUID id, String name) {}
        var targets = List.of(
                new Target("TICKET", ticket, "SUP-42"),
                new Target("USER", user, "Lan Tran"),
                new Target("PROJECT", project, "SUP"),
                new Target("DEPARTMENT", department, "Operations"),
                new Target("WIKI_SPACE", space, "Support"),
                new Target("WIKI_FOLDER", folder, "Guides"),
                new Target("WIKI_DOCUMENT", document, "On call"),
                new Target("WORKSPACE", workspace, "Example"));
        targets.forEach(target -> insertTarget(target.type(), target.id(), "{\"name\":\"Old name\"}"));
        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .extracting(row -> new Target(row.resourceType(), row.resourceId(), row.resourceName()))
                .containsExactlyInAnyOrderElementsOf(targets);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   ", "\t"})
    void usesEmailForMissingUserName_AC_003_10_BUG_821(String fullName) {
        UUID user = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, 'lan@example.test', ?, 'ACTIVE', now())
                """, user, fullName);
        insertTarget("USER", user, null);
        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .extracting(AuditEntryResponse::resourceName)
                .containsExactly("lan@example.test");
    }

    @Test
    void usesOnlyNonBlankStringDetailsForMissingTargets_AC_003_10_BUG_821() {
        insertTarget("WIKI_FOLDER", UUID.randomUUID(), "{\"name\":\"Removed\",\"title\":\"Ignored\"}");
        insertTarget("WIKI_DOCUMENT", UUID.randomUUID(), "{\"name\":\"  \",\"title\":\"Archived\"}");
        insertTarget("WIKI_DOCUMENT", UUID.randomUUID(), "{\"name\":42,\"title\":\"Guide\"}");
        insertTarget("WIKI_FOLDER", UUID.randomUUID(), "{\"name\":false,\"title\":\"  \"}");
        insertTarget("WIKI_DOCUMENT", UUID.randomUUID(), "{\"title\":42}");
        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .extracting(AuditEntryResponse::resourceName)
                .containsExactlyInAnyOrder("Removed", "Archived", "Guide", null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"chat_session", "JIRA_MAPPING", "OTHER"})
    void neverExposesDetailsForOtherTypes_AC_003_10_BUG_821(String type) {
        insertTarget(type, UUID.randomUUID(), "{\"name\":\"Private\",\"title\":\"Private title\"}");
        assertThat(service.findEntries(null, null, null, null, 0, 20, List.of()))
                .singleElement()
                .satisfies(row -> assertThat(row.resourceName()).isNull());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void looksUpTheSameIdOnlyInTheBoundWorkspace_AC_003_1_AC_003_10_BUG_821() throws Exception {
        var databases = TwoWorkspaceDatabases.create("audit_names");
        RoutingRunner.routing(databases.routingVariables())
                .withBean(AuditTargetNameRepository.class)
                .run(context -> {
                    var tenant = context.getBean(TenantContext.class);
                    var routed = context.getBean(JdbcTemplate.class);
                    var names = context.getBean(AuditTargetNameRepository.class);
                    UUID id = UUID.randomUUID();
                    String insert = "insert into department (public_id, name) values (?, ?)";
                    tenant.runIn(databases.b(), () -> {
                        routed.update(insert, id, "Other");
                        assertThat(names.findNames("DEPARTMENT", Set.of(id))).containsEntry(id, "Other");
                    });
                    tenant.runIn(databases.a(), () -> {
                        assertThat(names.findNames("DEPARTMENT", Set.of(id))).isEmpty();
                        routed.update(insert, id, "Local");
                        assertThat(names.findNames("DEPARTMENT", Set.of(id))).containsEntry(id, "Local");
                    });
                });
    }

    private void insertTarget(String type, UUID id, String details) {
        jdbc.update("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                values ('admin@example.test', 'DELETE', ?, ?, ?::jsonb, now())
                """, type, id, details);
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
