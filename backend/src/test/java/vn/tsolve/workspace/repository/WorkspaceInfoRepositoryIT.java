package vn.tsolve.workspace.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.workspace.entity.WorkspaceInfo;

@SpringBootTest
@Import(TwoTenantDatabases.class)
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
class WorkspaceInfoRepositoryIT {

    @Autowired
    private WorkspaceInfoRepository repository;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    @AfterEach
    void clean() {
        TwoTenantDatabases.tenantA().update("DELETE FROM workspace");
        TwoTenantDatabases.tenantB().update("DELETE FROM workspace");
    }

    @Test
    @DisplayName("AC-005.1 stores the bound Workspace id and setup fields with no Jira credential")
    void storesTheSetupFields() {
        UUID id = TwoTenantDatabases.ACME;
        scope.runIn(
                id,
                () -> repository.saveAndFlush(new WorkspaceInfo(
                        id, "Fake company", "https://fake.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421")));

        scope.runIn(id, () -> {
            assertThat(repository.findById(id)).hasValueSatisfying(workspace -> {
                assertThat(workspace.getId()).isEqualTo(id);
                assertThat(workspace.getCompanyName()).isEqualTo("Fake company");
                assertThat(workspace.getSignInProvider()).isEqualTo("GOOGLE");
                assertThat(workspace.getJiraSiteAddress()).isEqualTo("https://fake.atlassian.net");
                assertThat(workspace.getJiraCloudId()).isEqualTo("1324a887-45db-1bf4-1e99-ef0ff456d421");
                assertThat(workspace.getTokenExpiryDate()).isNull();
            });
            return null;
        });
        assertThat(TwoTenantDatabases.tenantA().queryForObject("SELECT singleton FROM workspace", Boolean.class))
                .isTrue();
        assertThat(TwoTenantDatabases.tenantB().queryForObject("SELECT count(*) FROM workspace", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("AC-005.11 singleton constraint refuses a second row even with a different Workspace id")
    void rejectsASecondRow() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        insertWorkspace(db, TwoTenantDatabases.ACME);

        assertThatThrownBy(() -> insertWorkspace(db, TwoTenantDatabases.BETA))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_workspace_singleton");
        assertThat(db.queryForObject("SELECT count(*) FROM workspace", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-005.11 singleton cannot be bypassed with false or null")
    void rejectsFalseOrNullSingleton() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        for (Boolean singleton : new Boolean[] {false, null}) {
            assertThatThrownBy(() -> db.update(
                            "INSERT INTO workspace (workspace_id, company_name, sign_in_provider, singleton)"
                                    + " VALUES (?, 'Fake company', 'GOOGLE', ?)",
                            UUID.randomUUID(),
                            singleton))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThat(db.queryForObject("SELECT count(*) FROM workspace", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("AC-005.1 schema uses the specified columns lengths nullability and explicit primary key")
    void matchesTheDataModel() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        assertThat(db.queryForList("""
                        SELECT column_name || ':' || data_type || ':' || is_nullable || ':' ||
                               coalesce(character_maximum_length::text, '-')
                          FROM information_schema.columns
                         WHERE table_schema = 'public' AND table_name = 'workspace'
                        """, String.class))
                .containsExactlyInAnyOrder(
                        "workspace_id:uuid:NO:-",
                        "company_name:character varying:NO:150",
                        "sign_in_provider:character varying:NO:30",
                        "jira_site_address:character varying:YES:255",
                        "service_account_email:character varying:YES:254",
                        "service_account_api_token:text:YES:-",
                        "token_expiry_date:date:YES:-",
                        "singleton:boolean:NO:-",
                        // KAN-344, changeset 042 (AC-005.1, AC-011.8)
                        "jira_cloud_id:character varying:YES:36",
                        // KAN-507, changeset 080 (AC-016.11)
                        "work_start:time without time zone:NO:-",
                        "work_end:time without time zone:NO:-",
                        "work_weekdays:character varying:NO:62",
                        "work_time_zone:character varying:NO:64");
        assertThat(db.queryForObject(
                        "SELECT conname FROM pg_constraint WHERE conrelid = 'workspace'::regclass AND contype = 'p'",
                        String.class))
                .isEqualTo("pk_workspace_info");
    }

    @Test
    @DisplayName("AC-005.1 legacy workspace rows are kept; the legacy tables that referenced them are gone (KAN-137)")
    void preservesLegacyRows() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        assertThat(db.queryForObject("SELECT count(*) FROM legacy_workspace WHERE id BETWEEN 1 AND 4", Integer.class))
                .isEqualTo(4);
        assertThat(db.queryForObject(
                        "SELECT to_regclass('resolved_ticket_snapshot') IS NULL AND to_regclass('solution') IS NULL",
                        Boolean.class))
                .isTrue();
    }

    @Test
    @DisplayName(
            "AC-005.1 the workspace changeset rolls back the new table and restores the legacy name and foreign keys")
    void rollsBackAndReappliesWorkspaceMigration_BUG_243() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantB();
        try (Connection connection = db.getDataSource().getConnection();
                ClassLoaderResourceAccessor resources = new ClassLoaderResourceAccessor();
                Liquibase liquibase = new Liquibase(
                        "db/changelog/db.changelog-master.xml",
                        resources,
                        DatabaseFactory.getInstance()
                                .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            var changesets = liquibase.getDatabaseChangeLog().getChangeSets();
            // Roll back the workspace changeset and every one added after it, so a later migration does not break
            // this test (BUG-243).
            var workspaceIndex = changesets.stream()
                    .map(changeSet -> changeSet.getId())
                    .toList()
                    .indexOf("035-workspace-info");
            assertThat(workspaceIndex).isNotNegative();
            try {
                liquibase.rollback(changesets.size() - workspaceIndex, "");
                assertThat(db.queryForObject("SELECT to_regclass('legacy_workspace')::text", String.class))
                        .isNull();
                assertThat(db.queryForObject("SELECT count(*) FROM workspace WHERE id BETWEEN 1 AND 4", Integer.class))
                        .isEqualTo(4);
                assertLegacyReferences(db, "workspace");
            } finally {
                liquibase.update("");
            }
        }
        assertThat(db.queryForObject("SELECT to_regclass('solution') IS NULL", Boolean.class))
                .isTrue();
        assertThat(db.queryForObject("SELECT count(*) FROM workspace", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("AC-016.11 a row stored before changeset 080 reads the default Working hours after it (WH-E7)")
    void fillsExistingRowsWithTheDefault_AC_016_11() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantB();
        try (Connection connection = db.getDataSource().getConnection();
                ClassLoaderResourceAccessor resources = new ClassLoaderResourceAccessor();
                Liquibase liquibase = new Liquibase(
                        "db/changelog/db.changelog-master.xml",
                        resources,
                        DatabaseFactory.getInstance()
                                .findCorrectDatabaseImplementation(new JdbcConnection(connection)))) {
            var changesets = liquibase.getDatabaseChangeLog().getChangeSets();
            var hoursIndex = changesets.stream()
                    .map(changeSet -> changeSet.getId())
                    .toList()
                    .indexOf("080-workspace-working-hours");
            assertThat(hoursIndex).isNotNegative();
            try {
                liquibase.rollback(changesets.size() - hoursIndex, "");
                assertThat(db.queryForObject(
                                "SELECT count(*) FROM information_schema.columns"
                                        + " WHERE table_name = 'workspace' AND column_name IN ('work_start', 'work_end', 'work_weekdays', 'work_time_zone')",
                                Integer.class))
                        .isZero();
                insertWorkspace(db, TwoTenantDatabases.BETA);
            } finally {
                liquibase.update("");
            }
        }
        UUID id = TwoTenantDatabases.BETA;
        assertThat(scope.runIn(id, () -> repository.findById(id).orElseThrow().workingHours()))
                .isEqualTo(WorkingHoursSettings.DEFAULT);
    }

    @Test
    @DisplayName("AC-016.11 AC-016.5 the CHECK refuses a start not earlier than the end")
    void refusesAnEmptyWindow_AC_016_11() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        for (String end : new String[] {"08:00", "07:30"}) {
            assertThatThrownBy(() -> db.update(
                            "INSERT INTO workspace (workspace_id, company_name, sign_in_provider, work_start, work_end)"
                                    + " VALUES (?, 'Fake company', 'GOOGLE', '08:00', ?::time)",
                            TwoTenantDatabases.ACME,
                            end))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("ck_workspace_work_window");
        }
    }

    private static void insertWorkspace(JdbcTemplate db, UUID id) {
        db.update(
                "INSERT INTO workspace (workspace_id, company_name, sign_in_provider) VALUES (?, 'Fake company', 'GOOGLE')",
                id);
    }

    private static void assertLegacyReferences(JdbcTemplate db, String target) {
        assertThat(db.queryForList("""
                        SELECT conrelid::regclass::text FROM pg_constraint
                         WHERE contype = 'f' AND confrelid = to_regclass(?)
                           AND conrelid IN ('resolved_ticket_snapshot'::regclass, 'solution'::regclass)
                        """, String.class, target))
                .containsExactlyInAnyOrderElementsOf(List.of("resolved_ticket_snapshot", "solution"));
    }
}
