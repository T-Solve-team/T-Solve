package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;

/** KAN-537: changeset 071-ticket-issue-assist on a database that already holds tickets and preview rows. */
class TicketIssueAssistMigrationIT {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static JdbcTemplate jdbc;
    private static UUID existingTicketId;
    private static Long existingPreviewId;

    @BeforeAll
    static void migrateASeededDatabase() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("ticket_issue_assist_migration");
        jdbc = new JdbcTemplate(dataSource);
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            int before = 0;
            for (var change : liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression())) {
                if (change.getId().equals("071-ticket-issue-assist")) {
                    break;
                }
                before++;
            }
            liquibase.update(before, new Contexts(), new LabelExpression());
            seed();
            liquibase.update(new Contexts(), new LabelExpression());
        }
    }

    private static void seed() {
        existingTicketId = jdbc.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title, root_cause, resolution_steps)
                values ('OLD-1', ?, 'CSV', 'PUBLISHED', 'Existing ticket', 'Root cause', 'Steps')
                returning ticket_id
                """, UUID.class, PROJECT_ID);
        existingPreviewId = jdbc.queryForObject("""
                insert into import_preview (owner, project_id, source, file_name)
                values ('pm@example.test', ?, 'CSV', 'tickets.csv')
                returning id
                """, Long.class, PROJECT_ID);
        jdbc.update("""
                insert into import_preview_row (preview_id, row_no, status, ticket_id, title)
                values (?, 1, 'VALID', 'ROW-1', 'Row title')
                """, existingPreviewId);
    }

    @Test
    void existingRowsDefaultToDepartmentScopeVersionOneAndNoSecurityLevel_AC_011_1_AC_013_1() {
        assertThat(jdbc.queryForMap(
                        "select solution_scope, version, replaces_ticket_id, update_assignee_id"
                                + " from ticket where ticket_id = ?",
                        existingTicketId))
                .containsEntry("solution_scope", "DEPARTMENT")
                .containsEntry("version", 1)
                .containsEntry("replaces_ticket_id", null)
                .containsEntry("update_assignee_id", null);

        assertThat(jdbc.queryForObject(
                        "select has_security_level from import_preview_row where preview_id = ? and row_no = 1",
                        Boolean.class,
                        existingPreviewId))
                .isFalse();

        assertThatThrownBy(() -> jdbc.update("""
                        insert into ticket (source_ticket_id, project_id, source, status, title,
                                            root_cause, resolution_steps, solution_scope)
                        values ('BAD-SCOPE', ?, 'CSV', 'PUBLISHED', 'Title', 'r', 's', 'GLOBAL')
                        """, PROJECT_ID)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void allowsMultipleVersionsPerTicketIdAndAtMostOneOpenNewVersion_AC_013_1() {
        UUID v1 = jdbc.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title, root_cause, resolution_steps)
                values ('VER-1', ?, 'CSV', 'UNPUBLISHED', 'Version 1', 'r', 's')
                returning ticket_id
                """, UUID.class, PROJECT_ID);

        UUID v2 = jdbc.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title,
                                    version, replaces_ticket_id)
                values ('VER-1', ?, 'UPDATE', 'DRAFT', 'Version 2', 2, ?)
                returning ticket_id
                """, UUID.class, PROJECT_ID, v1);
        assertThat(v2).isNotNull();

        // Duplicate (source_ticket_id, version) is rejected by uq_ticket_ticket_id_version.
        assertThatThrownBy(() -> jdbc.update("""
                        insert into ticket (source_ticket_id, project_id, source, status, title,
                                            root_cause, resolution_steps, version)
                        values ('VER-1', ?, 'UPDATE', 'PUBLISHED', 'Dup v2', 'r', 's', 2)
                        """, PROJECT_ID)).isInstanceOf(DataIntegrityViolationException.class);

        // A second open version replacing the same ticket is rejected by uq_ticket_open_version.
        assertThatThrownBy(() -> jdbc.update("""
                        insert into ticket (source_ticket_id, project_id, source, status, title,
                                            version, replaces_ticket_id)
                        values ('VER-1', ?, 'UPDATE', 'DRAFT', 'Second open', 3, ?)
                        """, PROJECT_ID, v1)).isInstanceOf(DataIntegrityViolationException.class);

        // Once v2 is REJECTED, a new open version (v3) replacing v1 is allowed.
        jdbc.update(
                "update ticket set root_cause = 'r', resolution_steps = 's', status = 'REJECTED'"
                        + " where ticket_id = ?",
                v2);
        UUID v3 = jdbc.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title,
                                    version, replaces_ticket_id)
                values ('VER-1', ?, 'UPDATE', 'DRAFT', 'Version 3', 3, ?)
                returning ticket_id
                """, UUID.class, PROJECT_ID, v1);
        assertThat(v3).isNotNull();
    }

    @Test
    void allowsNullRequiredSectionsOnlyForDraftTickets_AC_013_1() {
        UUID draftId = jdbc.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title,
                                    root_cause, resolution_steps)
                values ('DRAFT-NULL', ?, 'UPDATE', 'DRAFT', 'Draft without sections', null, null)
                returning ticket_id
                """, UUID.class, PROJECT_ID);
        assertThat(draftId).isNotNull();

        assertThatThrownBy(() -> jdbc.update("""
                        insert into ticket (source_ticket_id, project_id, source, status, title,
                                            root_cause, resolution_steps)
                        values ('PUB-NULL-RC', ?, 'CSV', 'PUBLISHED', 'Missing root cause', null, 'steps')
                        """, PROJECT_ID)).isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.update("""
                        insert into ticket (source_ticket_id, project_id, source, status, title,
                                            root_cause, resolution_steps)
                        values ('PENDING-NULL-RS', ?, 'SOLUTION_FORM', 'PENDING_REVIEW',
                                'Missing steps', 'root cause', null)
                        """, PROJECT_ID)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void acceptsNewDecisionValuesTicketReportAndSolutionVersionChangeAuditAction_AC_010_6_AC_013_17() {
        for (String decision : List.of("NEEDS_UPDATE", "STILL_RIGHT")) {
            jdbc.update(
                    "insert into ticket_decision (ticket_id, reviewer, decision) values (?, 'pm', ?)",
                    existingTicketId,
                    decision);
        }

        UUID reportId = jdbc.queryForObject("""
                insert into ticket_report (ticket_id, reporter_id, reason)
                values (?, ?, 'Steps no longer match the current UI')
                returning ticket_report_id
                """, UUID.class, existingTicketId, UUID.randomUUID());
        assertThat(reportId).isNotNull();

        UUID auditId = jdbc.queryForObject("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                values ('pm@example.test', 'SOLUTION_VERSION_CHANGE', 'TICKET', ?, now())
                returning audit_log_entry_id
                """, UUID.class, existingTicketId);
        assertThat(auditId).isNotNull();
    }

    @Test
    void rollsBackAndReappliesCleanly_AC_013_1() throws Exception {
        DataSource fresh = TwoTenantDatabases.emptyDatabase("ticket_issue_assist_rollback");
        try (var connection = fresh.getConnection();
                var liquibase = new Liquibase(
                        CHANGELOG,
                        new ClassLoaderResourceAccessor(),
                        DatabaseFactory.getInstance()
                                .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            liquibase.update("");
            var ids = liquibase.getDatabaseChangeLog().getChangeSets().stream()
                    .map(cs -> cs.getId())
                    .toList();
            int index = ids.indexOf("071-ticket-issue-assist");
            assertThat(index).isNotNegative();
            liquibase.rollback(ids.size() - index, "");
            liquibase.update("");
        }
        var freshJdbc = new JdbcTemplate(fresh);
        assertThat(freshJdbc.queryForObject("select to_regclass('ticket_report')::text", String.class))
                .isEqualTo("ticket_report");
    }
}
