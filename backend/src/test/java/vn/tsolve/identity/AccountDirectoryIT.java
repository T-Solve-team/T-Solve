package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;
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
import vn.tsolve.identity.service.AccountDirectory;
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
class AccountDirectoryIT {
    private static final DirectoryAccount ACTIVE =
            new DirectoryAccount(new UUID(539, 401), "active@directory.test", "Active User", true);
    private static final DirectoryAccount INACTIVE =
            new DirectoryAccount(new UUID(539, 402), "inactive@directory.test", null, false);
    private static final DirectoryAccount BETA_SAME_ID =
            new DirectoryAccount(ACTIVE.id(), "same-id@directory.test", "Beta User", false);
    private static final DirectoryAccount BETA_ONLY =
            new DirectoryAccount(new UUID(539, 403), "beta-only@directory.test", "Beta Only", true);

    @Autowired
    private AccountDirectory directory;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        insert(TwoTenantDatabases.tenantA(), ACTIVE, "ACTIVE");
        insert(TwoTenantDatabases.tenantA(), INACTIVE, "DEACTIVATED");
        insert(TwoTenantDatabases.tenantB(), BETA_SAME_ID, "DEACTIVATED");
        insert(TwoTenantDatabases.tenantB(), BETA_ONLY, "ACTIVE");
    }

    @AfterEach
    void cleanUp() {
        TwoTenantDatabases.tenantA().update("DELETE FROM app_user WHERE id IN (?, ?)", ACTIVE.id(), INACTIVE.id());
        TwoTenantDatabases.tenantB()
                .update("DELETE FROM app_user WHERE id IN (?, ?)", BETA_SAME_ID.id(), BETA_ONLY.id());
    }

    @Test
    void returnsBoundAccountIncludingInactive_AC_015_5() {
        assertThat(findIn(TwoTenantDatabases.ACME, ACTIVE.id())).contains(ACTIVE);
        assertThat(findIn(TwoTenantDatabases.ACME, INACTIVE.id())).contains(INACTIVE);
        assertThat(findIn(TwoTenantDatabases.BETA, ACTIVE.id())).contains(BETA_SAME_ID);
    }

    @Test
    void returnsEmptyForMissingOrOtherWorkspace_AC_015_5() {
        UUID missing = UUID.randomUUID();
        assertThat(findIn(TwoTenantDatabases.ACME, missing)).isEmpty();
        assertThat(findIn(TwoTenantDatabases.ACME, BETA_ONLY.id())).isEmpty();
        assertThat(findIn(TwoTenantDatabases.BETA, BETA_ONLY.id())).contains(BETA_ONLY);
        assertThat(findIn(TwoTenantDatabases.ACME, null)).isEmpty();
        assertThatThrownBy(() -> directory.findById(ACTIVE.id()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no Workspace is bound to this thread");
        assertThatThrownBy(() -> directory.findById(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("no Workspace is bound to this thread");
    }

    @Test
    void readsWithoutWritesAuditOrIdLogs_AC_015_6(CapturedOutput output) {
        JdbcTemplate tenant = TwoTenantDatabases.tenantA();
        List<List<String>> before = snapshot(tenant);
        UUID missing = UUID.randomUUID();
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(findIn(TwoTenantDatabases.ACME, ACTIVE.id())).contains(ACTIVE);
        assertThat(findIn(TwoTenantDatabases.ACME, INACTIVE.id())).contains(INACTIVE);
        assertThat(findIn(TwoTenantDatabases.ACME, missing)).isEmpty();

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(ACTIVE.id().toString(), INACTIVE.id().toString(), missing.toString());
        assertThat(snapshot(tenant)).isEqualTo(before);
    }

    private Optional<DirectoryAccount> findIn(UUID workspaceId, UUID accountId) {
        return scope.runIn(workspaceId, () -> directory.findById(accountId));
    }

    private static void insert(JdbcTemplate db, DirectoryAccount account, String status) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at) VALUES (?,?,?,?,now())",
                account.id(),
                account.email(),
                account.fullName(),
                status);
    }

    private static List<List<String>> snapshot(JdbcTemplate db) {
        return List.of("app_user", "user_role", "project_membership", "project", "department", "audit_log_entry")
                .stream()
                .map(table -> db.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class))
                .toList();
    }
}
