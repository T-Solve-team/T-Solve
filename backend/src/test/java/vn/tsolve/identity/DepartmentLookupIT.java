package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.common.session.lookup.DepartmentLookup;
import vn.tsolve.common.session.service.SessionService;
import vn.tsolve.identity.signin.port.TenantScope;

/** BUG-576: {@code /me} got no Department because no bean implemented the lookup (be-foundation AC-003.2). */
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
class DepartmentLookupIT {
    private static final UUID IT = new UUID(567, 1);
    private static final UUID CLOSED = new UUID(567, 2);
    private static final UUID MANAGER = new UUID(567, 11);
    private static final UUID RESOLVER = new UUID(567, 12);
    private static final UUID MANAGER_OF_CLOSED = new UUID(567, 13);
    private static final UUID MANAGER_WITHOUT_DEPARTMENT = new UUID(567, 14);

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @Autowired
    private DepartmentLookup lookup;

    @Autowired
    private SessionService session;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        clean();
        department(IT, "BUG-576 IT", "ACTIVE");
        department(CLOSED, "BUG-576 Closed", "INACTIVE");
        user(MANAGER, IT, "PROJECT_MANAGER");
        user(RESOLVER, IT, "TICKET_RESOLVER");
        user(MANAGER_OF_CLOSED, CLOSED, "PROJECT_MANAGER");
        user(MANAGER_WITHOUT_DEPARTMENT, null, "PROJECT_MANAGER");
    }

    @AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        db.update("DELETE FROM app_user WHERE email LIKE '%@bug567.test'");
        db.update("DELETE FROM department WHERE public_id IN (?, ?)", IT, CLOSED);
    }

    @Test
    void meCarriesTheDepartmentOfAProjectManager_BUG_576_AC_003_2() {
        var user = new TSolveUser(MANAGER, "pm@bug567.test", "Manager", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));

        var me = scope.runIn(TwoTenantDatabases.ACME, session::getMe);

        assertThat(me.department()).isEqualTo(new DepartmentRef(IT, "BUG-576 IT"));
        assertThat(me.departments()).containsExactly(new DepartmentRef(IT, "BUG-576 IT"));
    }

    @Test
    void meListsSeveralOwnDepartmentsByNameAndSinglesOutNone_AC_003_2_AC_003_3() {
        db.update("UPDATE department SET status = 'ACTIVE' WHERE public_id = ?", CLOSED);
        UserDepartmentFixtures.set(db, MANAGER, IT, CLOSED);
        var user = new TSolveUser(MANAGER, "pm@bug567.test", "Manager", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));

        var me = scope.runIn(TwoTenantDatabases.ACME, session::getMe);

        assertThat(me.department()).isNull();
        assertThat(me.departments())
                .containsExactly(new DepartmentRef(CLOSED, "BUG-576 Closed"), new DepartmentRef(IT, "BUG-576 IT"));
    }

    @Test
    void answersNoneForAnyoneElseAndForADepartmentThatIsNotActive_AC_003_2() {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(lookup.findDepartments(RESOLVER)).isEmpty();
            assertThat(lookup.findDepartments(MANAGER_OF_CLOSED)).isEmpty();
            assertThat(lookup.findDepartments(MANAGER_WITHOUT_DEPARTMENT)).isEmpty();
            assertThat(lookup.findDepartments(UUID.randomUUID())).isEmpty();
            return null;
        });
        assertThat(scope.runIn(TwoTenantDatabases.BETA, () -> lookup.findDepartments(MANAGER)))
                .isEmpty();
    }

    private void department(UUID id, String name, String status) {
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, ?, ?)", id, name, status);
    }

    private void user(UUID id, UUID department, String role) {
        db.update(
                "INSERT INTO app_user(id, email, status, created_at) VALUES (?, ?, 'ACTIVE', now())",
                id,
                id + "@bug567.test");
        if (department != null) {
            UserDepartmentFixtures.set(db, id, department);
        }
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
    }
}
