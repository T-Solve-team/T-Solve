package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.service.WorkspaceAccountReader;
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
@Import(TwoTenantDatabases.class)
class WorkspaceAccountReaderIT {

    private static final String FULL_NAME = "Ada Counted";

    @Autowired
    private WorkspaceAccountReader reader;

    @Autowired
    private TenantScope scope;

    private long activeBeforeInAcme;
    private long activeBeforeInBeta;

    @BeforeEach
    void seed() {
        activeBeforeInAcme = active(TwoTenantDatabases.tenantA());
        activeBeforeInBeta = active(TwoTenantDatabases.tenantB());
        insert(TwoTenantDatabases.tenantA(), new UUID(551, 1), "one@account-count.test", "ACTIVE");
        insert(TwoTenantDatabases.tenantA(), new UUID(551, 2), "two@account-count.test", "ACTIVE");
        insert(TwoTenantDatabases.tenantA(), new UUID(551, 3), "gone@account-count.test", "DEACTIVATED");
        insert(TwoTenantDatabases.tenantB(), new UUID(551, 4), "beta@account-count.test", "ACTIVE");
    }

    @AfterEach
    void cleanUp() {
        TwoTenantDatabases.tenantA().update("DELETE FROM app_user WHERE email LIKE '%@account-count.test'");
        TwoTenantDatabases.tenantB().update("DELETE FROM app_user WHERE email LIKE '%@account-count.test'");
    }

    @Test
    void countsOnlyActiveAccountsOfTheAskedWorkspace_AC_007_2() {
        assertThat(reader.countActiveAccounts(TwoTenantDatabases.ACME)).isEqualTo(activeBeforeInAcme + 2);
        assertThat(reader.countActiveAccounts(TwoTenantDatabases.BETA)).isEqualTo(activeBeforeInBeta + 1);
        assertThatThrownBy(scope::currentWorkspaceId).isInstanceOf(IllegalStateException.class);

        Throwable thrown = catchThrowable(() -> reader.countActiveAccounts(UUID.randomUUID()));

        assertThat(thrown).isInstanceOf(RuntimeException.class);
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            assertThat(current.toString()).doesNotContain("account-count.test", FULL_NAME);
        }
    }

    private static long active(JdbcTemplate db) {
        return db.queryForObject("SELECT count(*) FROM app_user WHERE status = 'ACTIVE'", Long.class);
    }

    private static void insert(JdbcTemplate db, UUID id, String email, String status) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,first_sign_in_at) VALUES (?,?,?,?,now(),null)",
                id,
                email,
                FULL_NAME,
                status);
    }
}
