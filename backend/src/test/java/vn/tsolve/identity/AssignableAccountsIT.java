package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.ArrayList;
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
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AssignableAccounts;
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
class AssignableAccountsIT {

    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;

    @Autowired
    private AssignableAccounts assignableAccounts;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    @AfterEach
    void clearUsers() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.execute("TRUNCATE app_user CASCADE");
        }
    }

    @Test
    void searchesActiveRoleHoldersByNameOrEmailIgnoringCase_AC_015_8(CapturedOutput output) {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID pm = UUID.randomUUID();
        UUID resolver = UUID.randomUUID();
        UUID km = UUID.randomUUID();
        insertAccount(acme, pm, "alice.pm@acme.test", "Alice Morgan", "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, resolver, "support.bob@acme.test", "Bob Tran", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(acme, km, "clara.km@acme.test", "Clara Nguyen", "ACTIVE", "KNOWLEDGE_MANAGER");

        List<List<String>> before = snapshot(acme);
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(searchIn(ACME, "mOrGaN", 20))
                .containsExactly(new DirectoryAccount(pm, "alice.pm@acme.test", "Alice Morgan", true));
        assertThat(searchIn(ACME, "SUPPORT.BOB", 20))
                .containsExactly(new DirectoryAccount(resolver, "support.bob@acme.test", "Bob Tran", true));
        assertThat(searchIn(ACME, "clara", 20))
                .containsExactly(new DirectoryAccount(km, "clara.km@acme.test", "Clara Nguyen", true));
        assertThat(searchIn(ACME, null, 20)).extracting(DirectoryAccount::id).containsExactly(pm, resolver, km);
        assertThat(searchIn(ACME, "", 20)).extracting(DirectoryAccount::id).containsExactly(pm, resolver, km);
        assertThat(searchIn(ACME, "no-such-person", 20)).isEmpty();

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(
                        pm.toString(),
                        resolver.toString(),
                        km.toString(),
                        "alice.pm@acme.test",
                        "support.bob@acme.test",
                        "clara.km@acme.test");
        assertThat(snapshot(acme)).isEqualTo(before);
    }

    @Test
    void excludesDeactivatedEmployeeOnlyAndAdminOnlyAccounts_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID eligible = UUID.randomUUID();
        insertAccount(acme, eligible, "match.eligible@acme.test", "Match Eligible", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(
                acme,
                UUID.randomUUID(),
                "match.deactivated.resolver@acme.test",
                "Match Deactivated Resolver",
                "DEACTIVATED",
                "TICKET_RESOLVER");
        insertAccount(
                acme,
                UUID.randomUUID(),
                "match.deactivated.pm@acme.test",
                "Match Deactivated PM",
                "DEACTIVATED",
                "PROJECT_MANAGER");
        insertAccount(
                acme,
                UUID.randomUUID(),
                "match.deactivated.km@acme.test",
                "Match Deactivated KM",
                "DEACTIVATED",
                "KNOWLEDGE_MANAGER");
        insertAccount(acme, UUID.randomUUID(), "match.employee@acme.test", "Match Employee", "ACTIVE");
        insertAccount(acme, UUID.randomUUID(), "match.admin@acme.test", "Match Admin", "ACTIVE", "ADMIN");

        assertThat(searchIn(ACME, "match", 20))
                .containsExactly(new DirectoryAccount(eligible, "match.eligible@acme.test", "Match Eligible", true));
        assertThat(searchIn(ACME, null, 20)).extracting(DirectoryAccount::id).containsExactly(eligible);
    }

    @Test
    void returnsAnAccountWithSeveralRolesOnce_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID dualRole = UUID.randomUUID();
        UUID multiRole = UUID.randomUUID();
        insertAccount(acme, dualRole, "dual@acme.test", "Dual Role", "ACTIVE", "PROJECT_MANAGER", "KNOWLEDGE_MANAGER");
        insertAccount(
                acme,
                multiRole,
                "multi@acme.test",
                "Multi Role",
                "ACTIVE",
                "PROJECT_MANAGER",
                "TICKET_RESOLVER",
                "KNOWLEDGE_MANAGER",
                "ADMIN");

        assertThat(searchIn(ACME, "role", 20)).extracting(DirectoryAccount::id).containsExactly(dualRole, multiRole);
        assertThat(searchIn(ACME, null, 20)).extracting(DirectoryAccount::id).containsExactly(dualRole, multiRole);
    }

    @Test
    void matchesWildcardCharactersLiterally_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID percent = UUID.randomUUID();
        UUID underscore = UUID.randomUUID();
        UUID backslash = UUID.randomUUID();
        UUID plain = UUID.randomUUID();
        insertAccount(acme, percent, "percent@acme.test", "Alice 100% Real", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(acme, underscore, "underscore@acme.test", "Bob a_b", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(acme, backslash, "backslash@acme.test", "Cara c\\d", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(acme, plain, "plain@acme.test", "Dan axb", "ACTIVE", "TICKET_RESOLVER");

        assertThat(searchIn(ACME, "%", 20)).extracting(DirectoryAccount::id).containsExactly(percent);
        assertThat(searchIn(ACME, "_", 20)).extracting(DirectoryAccount::id).containsExactly(underscore);
        assertThat(searchIn(ACME, "a_b", 20)).extracting(DirectoryAccount::id).containsExactly(underscore);
        assertThat(searchIn(ACME, "A_B", 20)).extracting(DirectoryAccount::id).containsExactly(underscore);
        assertThat(searchIn(ACME, "\\", 20)).extracting(DirectoryAccount::id).containsExactly(backslash);
    }

    @Test
    void findsAnUnnamedAccountByEmailAndSortsItLast_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID namedA = UUID.randomUUID();
        UUID namedB = UUID.randomUUID();
        UUID nullName = UUID.randomUUID();
        UUID emptyName = UUID.randomUUID();
        UUID blankName = UUID.randomUUID();

        insertAccount(acme, blankName, "aac.blank@acme.test", "   ", "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, namedB, "zara@acme.test", "Zara Named", "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, nullName, "aaa.null@acme.test", null, "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, emptyName, "aab.empty@acme.test", "", "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, namedA, "m.alpha@acme.test", "alpha named", "ACTIVE", "PROJECT_MANAGER");

        assertThat(searchIn(ACME, "AAA.NULL", 20))
                .containsExactly(new DirectoryAccount(nullName, "aaa.null@acme.test", null, true));
        assertThat(searchIn(ACME, "aab.empty", 20))
                .containsExactly(new DirectoryAccount(emptyName, "aab.empty@acme.test", "", true));
        assertThat(searchIn(ACME, null, 20))
                .extracting(DirectoryAccount::id)
                .containsExactly(namedA, namedB, nullName, emptyName, blankName);
    }

    @Test
    void returnsAtMostLimitOrderedByFullName_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        List<UUID> expectedIds = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<String> emails = new ArrayList<>();

        for (int i = 1; i <= 25; i++) {
            expectedIds.add(UUID.randomUUID());
            if (i == 5) {
                names.add("Assignee 05");
                emails.add("user05a@acme.test");
            } else if (i == 6) {
                names.add("assignee 05");
                emails.add("user05b@acme.test");
            } else {
                String prefix = i % 2 == 0 ? "assignee " : "Assignee ";
                names.add(prefix + String.format("%02d", i));
                emails.add("user" + String.format("%02d", i) + "@acme.test");
            }
        }

        for (int i = expectedIds.size() - 1; i >= 0; i--) {
            insertAccount(acme, expectedIds.get(i), emails.get(i), names.get(i), "ACTIVE", "TICKET_RESOLVER");
        }

        List<DirectoryAccount> result = searchIn(ACME, null, 20);
        assertThat(result).hasSize(20);
        assertThat(result).extracting(DirectoryAccount::id).containsExactlyElementsOf(expectedIds.subList(0, 20));
        assertThat(searchIn(ACME, null, 0)).isEmpty();
        assertThat(searchIn(ACME, null, -5)).isEmpty();
    }

    @Test
    void answersEligibilityOnlyForActiveRoleHolders_AC_015_8() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID activePm = UUID.randomUUID();
        UUID activeResolver = UUID.randomUUID();
        UUID activeKm = UUID.randomUUID();
        UUID activeAdminAndKm = UUID.randomUUID();
        UUID deactivatedResolver = UUID.randomUUID();
        UUID deactivatedPm = UUID.randomUUID();
        UUID employeeOnly = UUID.randomUUID();
        UUID adminOnly = UUID.randomUUID();

        insertAccount(acme, activePm, "pm@acme.test", "Active PM", "ACTIVE", "PROJECT_MANAGER");
        insertAccount(acme, activeResolver, "tr@acme.test", "Active TR", "ACTIVE", "TICKET_RESOLVER");
        insertAccount(acme, activeKm, "km@acme.test", "Active KM", "ACTIVE", "KNOWLEDGE_MANAGER");
        insertAccount(acme, activeAdminAndKm, "akm@acme.test", "Admin KM", "ACTIVE", "ADMIN", "KNOWLEDGE_MANAGER");
        insertAccount(acme, deactivatedResolver, "dtr@acme.test", "Deact TR", "DEACTIVATED", "TICKET_RESOLVER");
        insertAccount(acme, deactivatedPm, "dpm@acme.test", "Deact PM", "DEACTIVATED", "PROJECT_MANAGER");
        insertAccount(acme, employeeOnly, "emp@acme.test", "Employee", "ACTIVE");
        insertAccount(acme, adminOnly, "adm@acme.test", "Admin", "ACTIVE", "ADMIN");

        assertThat(isAssignableIn(ACME, activePm)).isTrue();
        assertThat(isAssignableIn(ACME, activeResolver)).isTrue();
        assertThat(isAssignableIn(ACME, activeKm)).isTrue();
        assertThat(isAssignableIn(ACME, activeAdminAndKm)).isTrue();

        assertThat(isAssignableIn(ACME, deactivatedResolver)).isFalse();
        assertThat(isAssignableIn(ACME, deactivatedPm)).isFalse();
        assertThat(isAssignableIn(ACME, employeeOnly)).isFalse();
        assertThat(isAssignableIn(ACME, adminOnly)).isFalse();
        assertThat(isAssignableIn(ACME, UUID.randomUUID())).isFalse();
        assertThat(isAssignableIn(ACME, null)).isFalse();
    }

    @Test
    void readsOnlyTheBoundWorkspace_AC_015_8() {
        UUID acmeAccount = UUID.randomUUID();
        UUID betaSameEmail = UUID.randomUUID();
        UUID betaOnly = UUID.randomUUID();

        insertAccount(
                TwoTenantDatabases.tenantA(),
                acmeAccount,
                "shared@example.test",
                "Shared Name",
                "ACTIVE",
                "PROJECT_MANAGER");
        insertAccount(
                TwoTenantDatabases.tenantB(),
                betaSameEmail,
                "shared@example.test",
                "Shared Name",
                "ACTIVE",
                "PROJECT_MANAGER");
        insertAccount(
                TwoTenantDatabases.tenantB(),
                betaOnly,
                "beta.only@beta.test",
                "Beta Only",
                "ACTIVE",
                "TICKET_RESOLVER");

        assertThat(searchIn(ACME, "shared", 20))
                .extracting(DirectoryAccount::id)
                .containsExactly(acmeAccount);
        assertThat(searchIn(ACME, "beta", 20)).isEmpty();
        assertThat(isAssignableIn(ACME, acmeAccount)).isTrue();
        assertThat(isAssignableIn(ACME, betaSameEmail)).isFalse();
        assertThat(isAssignableIn(ACME, betaOnly)).isFalse();

        assertThat(searchIn(BETA, "shared", 20))
                .extracting(DirectoryAccount::id)
                .containsExactly(betaSameEmail);
        assertThat(searchIn(BETA, null, 20)).extracting(DirectoryAccount::id).containsExactly(betaOnly, betaSameEmail);
        assertThat(isAssignableIn(BETA, betaSameEmail)).isTrue();
        assertThat(isAssignableIn(BETA, betaOnly)).isTrue();
        assertThat(isAssignableIn(BETA, acmeAccount)).isFalse();

        Throwable unbound = catchThrowable(scope::currentWorkspaceId);
        assertThatThrownBy(() -> assignableAccounts.search("shared", 20))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> assignableAccounts.search(null, 0))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> assignableAccounts.isAssignable(acmeAccount))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
        assertThatThrownBy(() -> assignableAccounts.isAssignable(null))
                .isExactlyInstanceOf(unbound.getClass())
                .hasMessage(unbound.getMessage());
    }

    private List<DirectoryAccount> searchIn(UUID workspaceId, String q, int limit) {
        return scope.runIn(workspaceId, () -> assignableAccounts.search(q, limit));
    }

    private boolean isAssignableIn(UUID workspaceId, UUID accountId) {
        return scope.runIn(workspaceId, () -> assignableAccounts.isAssignable(accountId));
    }

    private static void insertAccount(
            JdbcTemplate db, UUID id, String email, String fullName, String status, String... roles) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, ?, now())",
                id,
                email,
                fullName,
                status);
        for (String role : roles) {
            db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
        }
    }

    private static List<List<String>> snapshot(JdbcTemplate db) {
        return List.of("app_user", "user_role", "audit_log_entry").stream()
                .map(table -> db.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class))
                .toList();
    }
}
