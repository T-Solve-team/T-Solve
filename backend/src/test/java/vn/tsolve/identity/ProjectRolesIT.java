package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.signin.port.TenantScope;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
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
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
@ExtendWith(OutputCaptureExtension.class)
class ProjectRolesIT {
    private static final UUID DEPARTMENT = new UUID(539, 101);
    private static final UUID PROJECT = new UUID(539, 201);
    private static final UUID OTHER_PROJECT = new UUID(539, 202);
    private static final UUID MANAGER = new UUID(539, 301);
    private static final UUID RESOLVER = new UUID(539, 302);
    private static final UUID INACTIVE_MANAGER = new UUID(539, 303);
    private static final UUID INACTIVE_RESOLVER = new UUID(539, 304);
    private static final UUID BETA_PROJECT = new UUID(539, 203);
    private static final UUID BETA_ACCOUNT = new UUID(539, 305);
    private static final UUID SECOND_MANAGER = new UUID(539, 306);

    @Autowired
    private ProjectRoles roles;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        for (JdbcTemplate db : List.of(acme, beta)) {
            db.update("INSERT INTO department(public_id,name) VALUES (?,?)", DEPARTMENT, "Project Roles Fixture");
        }
        project(acme, PROJECT, "ROLES-ACME");
        project(acme, OTHER_PROJECT, "ROLES-OTHER");
        project(beta, BETA_PROJECT, "ROLES-BETA");
        account(acme, MANAGER, "ACTIVE");
        account(acme, RESOLVER, "ACTIVE");
        account(beta, BETA_ACCOUNT, "ACTIVE");
        membership(acme, MANAGER, PROJECT, "PROJECT_MANAGER");
        membership(acme, RESOLVER, PROJECT, "MEMBER");
        membership(beta, BETA_ACCOUNT, BETA_PROJECT, "PROJECT_MANAGER");
    }

    @AfterEach
    void cleanUp() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM app_user WHERE email LIKE '%@project-roles-fixture.test'");
            db.update("DELETE FROM project WHERE public_id IN (?, ?, ?)", PROJECT, OTHER_PROJECT, BETA_PROJECT);
            db.update("DELETE FROM department WHERE public_id = ?", DEPARTMENT);
        }
    }

    @Test
    void resolvesUsingPublicProjectId_AC_015_1() {
        long internalKey = TwoTenantDatabases.tenantA()
                .queryForObject("SELECT project_id FROM project WHERE public_id = ?", Long.class, PROJECT);
        UUID internalKeyAsUuid = new UUID(0, internalKey);

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(roles.projectManagers(PROJECT)).containsExactly(MANAGER);
            assertThat(roles.resolvers(PROJECT)).containsExactly(RESOLVER);
            assertThat(roles.isProjectManager(MANAGER, PROJECT)).isTrue();
            assertThat(roles.isResolver(RESOLVER, PROJECT)).isTrue();
            assertThat(roles.projectManagers(internalKeyAsUuid)).isEmpty();
            assertThat(roles.resolvers(internalKeyAsUuid)).isEmpty();
            assertThat(roles.isProjectManager(MANAGER, internalKeyAsUuid)).isFalse();
            assertThat(roles.isResolver(RESOLVER, internalKeyAsUuid)).isFalse();
            return null;
        });
    }

    @Test
    void givesActiveManagersPrecedence_AC_015_2() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        account(db, INACTIVE_MANAGER, "DEACTIVATED");
        account(db, INACTIVE_RESOLVER, "DEACTIVATED");
        account(db, SECOND_MANAGER, "ACTIVE");
        membership(db, SECOND_MANAGER, PROJECT, "PROJECT_MANAGER");
        membership(db, INACTIVE_MANAGER, PROJECT, "PROJECT_MANAGER");
        membership(db, INACTIVE_RESOLVER, PROJECT, "MEMBER");
        membership(db, MANAGER, OTHER_PROJECT, "MEMBER");
        db.update("INSERT INTO user_role(user_id,role,assigned_at) VALUES (?,'TICKET_RESOLVER',now())", MANAGER);

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(roles.projectManagers(PROJECT)).containsExactlyInAnyOrder(MANAGER, SECOND_MANAGER);
            assertThat(roles.resolvers(PROJECT)).containsExactly(RESOLVER);
            assertThat(roles.isResolver(MANAGER, PROJECT)).isFalse();
            assertThat(roles.isProjectManager(RESOLVER, PROJECT)).isFalse();
            assertThat(roles.isProjectManager(INACTIVE_MANAGER, PROJECT)).isFalse();
            assertThat(roles.isResolver(INACTIVE_RESOLVER, PROJECT)).isFalse();
            assertThat(roles.resolvers(OTHER_PROJECT)).containsExactly(MANAGER);
            assertThat(roles.isResolver(MANAGER, OTHER_PROJECT)).isTrue();
            return null;
        });
    }

    /** The tracker gives an Issue nobody knows to the oldest Account when all else is equal. */
    @Test
    void listsResolversInTheOrderTheyWereAdded_tracker_AC_023_14() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID oldest = new UUID(539, 399);
        account(db, oldest, "ACTIVE");
        membership(db, oldest, PROJECT, "MEMBER");
        db.update("UPDATE app_user SET created_at = created_at - interval '1 day' WHERE id = ?", oldest);

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(roles.resolvers(PROJECT)).containsExactly(oldest, RESOLVER);
            return null;
        });
    }

    @Test
    void handlesNullUnknownAndUnbound_AC_015_3() {
        UUID unknown = UUID.randomUUID();
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            for (UUID project : Arrays.asList(null, unknown, BETA_PROJECT)) {
                assertThat(roles.projectManagers(project)).isEmpty();
                assertThat(roles.resolvers(project)).isEmpty();
                assertThat(roles.isProjectManager(MANAGER, project)).isFalse();
                assertThat(roles.isResolver(RESOLVER, project)).isFalse();
            }
            for (UUID account : Arrays.asList(null, unknown, BETA_ACCOUNT)) {
                assertThat(roles.isProjectManager(account, PROJECT)).isFalse();
                assertThat(roles.isResolver(account, PROJECT)).isFalse();
            }
            return null;
        });
        assertThat(scope.runIn(TwoTenantDatabases.BETA, () -> roles.projectManagers(BETA_PROJECT)))
                .containsExactly(BETA_ACCOUNT);

        Throwable unbound = catchThrowable(scope::currentWorkspaceId);
        assertThatThrownBy(() -> roles.projectManagers(null))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> roles.resolvers(unknown))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> roles.isProjectManager(null, PROJECT))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> roles.isResolver(RESOLVER, null))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
    }

    @Test
    void readsWithoutWritesAuditOrIdLogs_AC_015_6(CapturedOutput output) {
        List<List<String>> before = snapshot(TwoTenantDatabases.tenantA());
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            roles.projectManagers(PROJECT);
            roles.resolvers(PROJECT);
            roles.isProjectManager(MANAGER, PROJECT);
            roles.isResolver(RESOLVER, PROJECT);
            return null;
        });

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(MANAGER.toString(), RESOLVER.toString(), PROJECT.toString(), DEPARTMENT.toString());
        assertThat(snapshot(TwoTenantDatabases.tenantA())).isEqualTo(before);
    }

    private static List<List<String>> snapshot(JdbcTemplate db) {
        return List.of("app_user", "user_role", "project_membership", "project", "department", "audit_log_entry")
                .stream()
                .map(table -> db.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class))
                .toList();
    }

    private static void project(JdbcTemplate db, UUID id, String key) {
        db.update("""
                INSERT INTO project(public_id, department_id, jira_project_key)
                SELECT ?, department_id, ? FROM department WHERE public_id = ?
                """, id, key, DEPARTMENT);
    }

    private static void account(JdbcTemplate db, UUID id, String status) {
        db.update(
                "INSERT INTO app_user(id,email,status,created_at) VALUES (?,?,?,now())",
                id,
                id + "@project-roles-fixture.test",
                status);
    }

    private static void membership(JdbcTemplate db, UUID account, UUID project, String role) {
        db.update(
                "INSERT INTO project_membership(user_id,project_id,role_in_project) VALUES (?,?,?)",
                account,
                project,
                role);
    }
}
