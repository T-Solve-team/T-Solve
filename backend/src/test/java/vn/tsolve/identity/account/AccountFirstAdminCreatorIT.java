package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.FirstAdminCreator;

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
@ExtendWith(OutputCaptureExtension.class)
class AccountFirstAdminCreatorIT {

    private static final UUID SIGNED_IN = new UUID(529, 1);
    private static final UUID NEVER = new UUID(529, 2);
    private static final UUID DEACTIVATED_SIGNED_IN = new UUID(529, 3);
    private static final UUID DEACTIVATED_NEVER = new UUID(529, 4);
    private static final UUID BETA_ONLY = new UUID(529, 5);

    @Autowired
    private FirstAdminCreator creator;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        insert(TwoTenantDatabases.tenantA(), SIGNED_IN, "signed@first-admin.test", "ACTIVE", "now()");
        insert(TwoTenantDatabases.tenantA(), NEVER, "never@first-admin.test", "ACTIVE", "null");
        insert(TwoTenantDatabases.tenantA(), DEACTIVATED_SIGNED_IN, "gone@first-admin.test", "DEACTIVATED", "now()");
        insert(TwoTenantDatabases.tenantA(), DEACTIVATED_NEVER, "idle@first-admin.test", "DEACTIVATED", "null");
        insert(TwoTenantDatabases.tenantB(), BETA_ONLY, "beta@first-admin.test", "ACTIVE", "now()");
    }

    @AfterEach
    void cleanUp() {
        TwoTenantDatabases.tenantA().update("DELETE FROM app_user WHERE email LIKE '%@first-admin.test'");
        TwoTenantDatabases.tenantB().update("DELETE FROM app_user WHERE email LIKE '%@first-admin.test'");
    }

    @Test
    void checksFirstSignInForAnyStatus_AC_010_9(CapturedOutput output) {
        JdbcTemplate tenant = TwoTenantDatabases.tenantA();
        List<String> before = snapshot(tenant);
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(check(TwoTenantDatabases.ACME, SIGNED_IN)).isTrue();
        assertThat(check(TwoTenantDatabases.ACME, NEVER)).isFalse();
        assertThat(check(TwoTenantDatabases.ACME, DEACTIVATED_SIGNED_IN)).isTrue();
        assertThat(check(TwoTenantDatabases.ACME, DEACTIVATED_NEVER)).isFalse();

        assertThat(snapshot(tenant)).isEqualTo(before);
        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain("first-admin.test");
    }

    @Test
    void throwsForUnboundMismatchOrMissingAccount_AC_010_10() {
        assertThatThrownBy(() -> creator.hasSignedIn(TwoTenantDatabases.ACME, SIGNED_IN))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> scope.runIn(
                        TwoTenantDatabases.BETA, () -> creator.hasSignedIn(TwoTenantDatabases.ACME, SIGNED_IN)))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> check(TwoTenantDatabases.ACME, UUID.randomUUID()))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> check(TwoTenantDatabases.ACME, BETA_ONLY)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> check(TwoTenantDatabases.ACME, null)).isInstanceOf(RuntimeException.class);
    }

    private boolean check(UUID workspaceId, UUID accountId) {
        return scope.runIn(workspaceId, () -> creator.hasSignedIn(workspaceId, accountId));
    }

    private static void insert(JdbcTemplate db, UUID id, String email, String status, String firstSignIn) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,first_sign_in_at) VALUES (?,?,?,?,now(),"
                        + firstSignIn + ")",
                id,
                email,
                "Name",
                status);
    }

    private static List<String> snapshot(JdbcTemplate db) {
        return db.queryForList("SELECT to_jsonb(t)::text FROM app_user t ORDER BY 1", String.class);
    }
}
