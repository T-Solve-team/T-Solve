package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;

/** U6, AC-013.17: changeset 079 relabels SOLUTION_UPDATE audit rows to SOLUTION_VERSION_CHANGE with details.step. */
class AuditActionRenameMigrationIT {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    private static final String CHANGESET = "079-ticket-audit-solution-version-change";
    private static final String UPDATE_ASSIGNED_CHANGESET = "083-audit-update-assigned";

    private static JdbcTemplate jdbc;
    private static final UUID STARTED = UUID.randomUUID();
    private static final UUID SAVED = UUID.randomUUID();
    private static final UUID REPLACED = UUID.randomUUID();
    private static final UUID UNRELATED = UUID.randomUUID();

    @BeforeAll
    static void migrateADatabaseWithOldAuditRows() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("audit_action_rename_migration");
        jdbc = new JdbcTemplate(dataSource);
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            liquibase.update(changesetsBefore(liquibase), new Contexts(), new LabelExpression());
            seed();
            liquibase.update(new Contexts(), new LabelExpression());
        }
    }

    private static void seed() {
        oldEntry("SOLUTION_UPDATE", STARTED, "START");
        oldEntry("SOLUTION_UPDATE", SAVED, "SAVE");
        oldEntry("DEPARTMENT_CHANGE", UNRELATED, "UPDATE");
    }

    private static void oldEntry(String action, UUID target, String operation) {
        jdbc.update("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                values ('pm@example.test', ?, 'TICKET', ?,
                        jsonb_build_object('operation', ?::text, 'ticketId', ?::text, 'replacesTicketId', ?::text),
                        now())
                """, action, target, operation, target.toString(), REPLACED.toString());
    }

    @Test
    void relabelsOldRowsAndRenamesOperationToStep_U6_AC_013_17() {
        assertThat(entry(STARTED))
                .containsEntry("action", "SOLUTION_VERSION_CHANGE")
                .containsEntry("step", "CREATE")
                .containsEntry("operation", null)
                .containsEntry("ticketId", STARTED.toString())
                .containsEntry("replacesTicketId", REPLACED.toString());
        assertThat(entry(SAVED))
                .containsEntry("action", "SOLUTION_VERSION_CHANGE")
                .containsEntry("step", "SAVE")
                .containsEntry("operation", null);
        assertThat(jdbc.queryForObject(
                        "select count(*) from audit_log_entry where action = 'SOLUTION_UPDATE'", Integer.class))
                .isZero();
    }

    @Test
    void leavesOtherActionsAsTheyWere_U6() {
        assertThat(entry(UNRELATED))
                .containsEntry("action", "DEPARTMENT_CHANGE")
                .containsEntry("operation", "UPDATE")
                .containsEntry("step", null);
    }

    @Test
    void refusesTheOldActionAndKeepsTheLogAppendOnly_U6_AC_013_17() {
        assertThatThrownBy(() -> jdbc.update("""
                        insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                        values ('pm@example.test', 'SOLUTION_UPDATE', 'TICKET', ?, now())
                        """, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                values ('pm@example.test', 'SOLUTION_VERSION_CHANGE', 'TICKET', ?, now())
                """, UUID.randomUUID());

        assertThatThrownBy(() -> jdbc.update(
                        "update audit_log_entry set actor_email = 'x@example.test' where target_id = ?", STARTED))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void rollsBackToTheOldActionAndOperation_U6() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("audit_action_rename_rollback");
        var db = new JdbcTemplate(dataSource);
        UUID started = UUID.randomUUID();
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            liquibase.update(changesetsBefore(liquibase) + 1, new Contexts(), new LabelExpression());
            db.update("""
                    insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                    values ('pm@example.test', 'SOLUTION_VERSION_CHANGE', 'TICKET', ?,
                            jsonb_build_object('step', 'CREATE'), now())
                    """, started);

            liquibase.rollback(1, null);
        }

        assertThat(db.queryForMap(
                        "select action, details->>'operation' as operation, details->>'step' as step"
                                + " from audit_log_entry where target_id = ?",
                        started))
                .containsEntry("action", "SOLUTION_UPDATE")
                .containsEntry("operation", "START")
                .containsEntry("step", null);
    }

    @Test
    void relabelsAssignUpdateRows_BUG_461() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("audit_update_assigned_migration");
        var db = new JdbcTemplate(dataSource);
        UUID assigned = UUID.randomUUID();
        UUID assignee = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            int before = changesetsBefore(liquibase, UPDATE_ASSIGNED_CHANGESET);
            liquibase.update(before, new Contexts(), new LabelExpression());
            db.update("""
                    insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                    values ('pm@example.test', 'ASSIGN_UPDATE', 'TICKET', ?,
                            jsonb_build_object('assigneeId', ?::text), now())
                    """, assigned, assignee.toString());
            db.update("""
                    insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                    values ('pm@example.test', 'DEPARTMENT_CHANGE', 'DEPARTMENT', ?, now())
                    """, other);
            liquibase.update(new Contexts(), new LabelExpression());
        }

        assertThat(db.queryForMap(
                        "select action, details->>'assigneeId' as assignee from audit_log_entry where target_id = ?",
                        assigned))
                .containsEntry("action", "UPDATE_ASSIGNED")
                .containsEntry("assignee", assignee.toString());
        assertThat(db.queryForObject(
                        "select count(*) from audit_log_entry where action = 'ASSIGN_UPDATE'", Integer.class))
                .isZero();
        assertThat(db.queryForObject("select action from audit_log_entry where target_id = ?", String.class, other))
                .isEqualTo("DEPARTMENT_CHANGE");

        assertThatThrownBy(() -> db.update("""
                        insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                        values ('pm@example.test', 'ASSIGN_UPDATE', 'TICKET', ?, now())
                        """, UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
        db.update("""
                insert into audit_log_entry (actor_email, action, target_type, target_id, created_at)
                values ('pm@example.test', 'UPDATE_ASSIGNED', 'TICKET', ?, now())
                """, UUID.randomUUID());
        assertThatThrownBy(() -> db.update(
                        "update audit_log_entry set actor_email = 'x@example.test' where target_id = ?", assigned))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void rollsBackUpdateAssignedToAssignUpdate_BUG_461() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("audit_update_assigned_rollback");
        var db = new JdbcTemplate(dataSource);
        UUID assigned = UUID.randomUUID();
        UUID assignee = UUID.randomUUID();
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            int upTo083 = changesetsBefore(liquibase, UPDATE_ASSIGNED_CHANGESET) + 1;
            liquibase.update(upTo083, new Contexts(), new LabelExpression());
            db.update("""
                    insert into audit_log_entry (actor_email, action, target_type, target_id, details, created_at)
                    values ('pm@example.test', 'UPDATE_ASSIGNED', 'TICKET', ?,
                            jsonb_build_object('assigneeId', ?::text), now())
                    """, assigned, assignee.toString());

            liquibase.rollback(1, null);
        }

        assertThat(db.queryForMap(
                        "select action, details->>'assigneeId' as assignee from audit_log_entry where target_id = ?",
                        assigned))
                .containsEntry("action", "ASSIGN_UPDATE")
                .containsEntry("assignee", assignee.toString());
    }

    private static int changesetsBefore(Liquibase liquibase) throws Exception {
        return changesetsBefore(liquibase, CHANGESET);
    }

    private static int changesetsBefore(Liquibase liquibase, String changesetId) throws Exception {
        int before = 0;
        for (var change : liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression())) {
            if (change.getId().equals(changesetId)) {
                return before;
            }
            before++;
        }
        return before;
    }

    private static Map<String, Object> entry(UUID target) {
        return jdbc.queryForMap("""
                select action, details->>'step' as step, details->>'operation' as operation,
                       details->>'ticketId' as "ticketId", details->>'replacesTicketId' as "replacesTicketId"
                from audit_log_entry where target_id = ?
                """, target);
    }
}
