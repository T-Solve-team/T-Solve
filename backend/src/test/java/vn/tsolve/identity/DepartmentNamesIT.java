package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.List;
import java.util.Map;
import java.util.Set;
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
import vn.tsolve.identity.service.DepartmentNames;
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
class DepartmentNamesIT {

    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;
    private static final String NAME_PREFIX = "DeptNamesIT ";

    @Autowired
    private DepartmentNames departmentNames;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    @AfterEach
    void clearDepartments() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM department WHERE name LIKE ?", NAME_PREFIX + "%");
        }
    }

    @Test
    void returnsNamesOfActiveAndDeletedDepartments_AC_015_11(CapturedOutput output) {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID activeId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        UUID unrequestedId = UUID.randomUUID();
        insertDepartment(acme, activeId, NAME_PREFIX + "Active", "ACTIVE");
        insertDepartment(acme, deletedId, NAME_PREFIX + "Deleted", "DELETED");
        insertDepartment(acme, unrequestedId, NAME_PREFIX + "Unrequested", "ACTIVE");

        List<List<String>> before = snapshot(acme);
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        Map<UUID, String> expected = Map.of(activeId, NAME_PREFIX + "Active", deletedId, NAME_PREFIX + "Deleted");
        assertThat(namesIn(ACME, Set.of(activeId, deletedId))).containsExactlyInAnyOrderEntriesOf(expected);
        assertThat(namesIn(ACME, Set.of(deletedId)))
                .containsExactlyInAnyOrderEntriesOf(Map.of(deletedId, NAME_PREFIX + "Deleted"));

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(activeId.toString(), deletedId.toString(), unrequestedId.toString());
        assertThat(snapshot(acme)).isEqualTo(before);
    }

    @Test
    void omitsUnknownIdsAndAnswersEmptyForEmptySet_AC_015_11() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID activeId = UUID.randomUUID();
        UUID deletedId = UUID.randomUUID();
        UUID unknownId = UUID.randomUUID();
        String activeName = NAME_PREFIX + "Known Active";
        String deletedName = NAME_PREFIX + "Known Deleted";
        insertDepartment(acme, activeId, activeName, "ACTIVE");
        insertDepartment(acme, deletedId, deletedName, "DELETED");

        Set<UUID> requested = Set.of(activeId, deletedId, unknownId);
        Map<UUID, String> expected = Map.of(activeId, activeName, deletedId, deletedName);
        assertThat(namesIn(ACME, requested)).containsExactlyInAnyOrderEntriesOf(expected);
        assertThat(namesIn(ACME, Set.of(unknownId))).isEmpty();
        assertThat(namesIn(ACME, Set.of())).isEmpty();
        assertThat(namesIn(ACME, null)).isEmpty();
    }

    @Test
    void readsOnlyTheBoundWorkspace_AC_015_11() {
        UUID sharedId = UUID.randomUUID();
        UUID acmeOnlyId = UUID.randomUUID();
        UUID betaOnlyId = UUID.randomUUID();

        String acmeShared = NAME_PREFIX + "Acme Shared";
        String acmeDeleted = NAME_PREFIX + "Acme Deleted";
        String betaShared = NAME_PREFIX + "Beta Shared";
        String betaDeleted = NAME_PREFIX + "Beta Deleted";
        insertDepartment(TwoTenantDatabases.tenantA(), sharedId, acmeShared, "ACTIVE");
        insertDepartment(TwoTenantDatabases.tenantA(), acmeOnlyId, acmeDeleted, "DELETED");
        insertDepartment(TwoTenantDatabases.tenantB(), sharedId, betaShared, "ACTIVE");
        insertDepartment(TwoTenantDatabases.tenantB(), betaOnlyId, betaDeleted, "DELETED");

        Set<UUID> allIds = Set.of(sharedId, acmeOnlyId, betaOnlyId);
        Map<UUID, String> expectedAcme = Map.of(sharedId, acmeShared, acmeOnlyId, acmeDeleted);
        Map<UUID, String> expectedBeta = Map.of(sharedId, betaShared, betaOnlyId, betaDeleted);
        assertThat(namesIn(ACME, allIds)).containsExactlyInAnyOrderEntriesOf(expectedAcme);
        assertThat(namesIn(BETA, allIds)).containsExactlyInAnyOrderEntriesOf(expectedBeta);

        Throwable unbound = catchThrowable(scope::currentWorkspaceId);
        assertThatThrownBy(() -> departmentNames.names(Set.of(sharedId)))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> departmentNames.names(Set.of()))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> departmentNames.names(null))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
    }

    private Map<UUID, String> namesIn(UUID workspaceId, Set<UUID> ids) {
        return scope.runIn(workspaceId, () -> departmentNames.names(ids));
    }

    private static void insertDepartment(JdbcTemplate db, UUID publicId, String name, String status) {
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, ?, ?)", publicId, name, status);
    }

    private static List<List<String>> snapshot(JdbcTemplate db) {
        return List.of("department", "audit_log_entry").stream()
                .map(table -> db.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class))
                .toList();
    }
}
