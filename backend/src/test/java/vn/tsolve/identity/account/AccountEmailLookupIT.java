package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import vn.tsolve.platform.service.AccountEmailLookup;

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
class AccountEmailLookupIT {

    private static final UUID ACTIVE = new UUID(530, 1);
    private static final UUID DEACTIVATED = new UUID(530, 2);
    private static final UUID BETA_ONLY = new UUID(530, 3);

    private static final String ACTIVE_EMAIL = "active@email-lookup.test";
    private static final String DEACTIVATED_EMAIL = "gone@email-lookup.test";
    private static final String BETA_EMAIL = "beta@email-lookup.test";
    private static final String FULL_NAME = "Ada Lookup";

    @Autowired
    private AccountEmailLookup lookup;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        insert(TwoTenantDatabases.tenantA(), ACTIVE, ACTIVE_EMAIL, "ACTIVE");
        insert(TwoTenantDatabases.tenantA(), DEACTIVATED, DEACTIVATED_EMAIL, "DEACTIVATED");
        insert(TwoTenantDatabases.tenantB(), BETA_ONLY, BETA_EMAIL, "ACTIVE");
    }

    @AfterEach
    void cleanUp() {
        TwoTenantDatabases.tenantA().update("DELETE FROM app_user WHERE email LIKE '%@email-lookup.test'");
        TwoTenantDatabases.tenantB().update("DELETE FROM app_user WHERE email LIKE '%@email-lookup.test'");
    }

    @Test
    @DisplayName("AC-010.11 emailOf returns the Account's email in the bound Workspace whatever its status, changes "
            + "nothing and logs no email")
    void returnsTheEmailWhateverTheStatusAndLogsNothing_AC_010_11(CapturedOutput output) {
        JdbcTemplate tenant = TwoTenantDatabases.tenantA();
        List<String> before = snapshot(tenant);
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(emailOf(TwoTenantDatabases.ACME, ACTIVE)).isEqualTo(ACTIVE_EMAIL);
        assertThat(emailOf(TwoTenantDatabases.ACME, DEACTIVATED)).isEqualTo(DEACTIVATED_EMAIL);

        assertThat(snapshot(tenant)).isEqualTo(before);
        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain("email-lookup.test")
                .doesNotContain(FULL_NAME);
    }

    @Test
    @DisplayName("AC-010.11 emailOf throws without any Account data when no Workspace is bound, another one is bound, "
            + "or the Account is unknown")
    void throwsWithoutAccountDataForUnboundMismatchOrUnknownAccount_AC_010_11() {
        assertThrowsWithoutAccountData(() -> lookup.emailOf(TwoTenantDatabases.ACME, ACTIVE));
        assertThrowsWithoutAccountData(
                () -> scope.runIn(TwoTenantDatabases.BETA, () -> lookup.emailOf(TwoTenantDatabases.ACME, ACTIVE)));
        assertThrowsWithoutAccountData(() -> emailOf(TwoTenantDatabases.ACME, UUID.randomUUID()));
        assertThrowsWithoutAccountData(() -> emailOf(TwoTenantDatabases.ACME, BETA_ONLY));
        assertThrowsWithoutAccountData(() -> emailOf(TwoTenantDatabases.ACME, null));
    }

    private String emailOf(UUID workspaceId, UUID accountId) {
        return scope.runIn(workspaceId, () -> lookup.emailOf(workspaceId, accountId));
    }

    private static void assertThrowsWithoutAccountData(Supplier<String> call) {
        Throwable thrown = catchThrowable(call::get);

        assertThat(thrown).isInstanceOf(RuntimeException.class);
        StringBuilder chain = new StringBuilder();
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            chain.append(current).append('\n');
        }
        assertThat(chain.toString()).doesNotContain("email-lookup.test").doesNotContain(FULL_NAME);
    }

    private static void insert(JdbcTemplate db, UUID id, String email, String status) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,first_sign_in_at) VALUES (?,?,?,?,now(),null)",
                id,
                email,
                FULL_NAME,
                status);
    }

    private static List<String> snapshot(JdbcTemplate db) {
        return db.queryForList("SELECT to_jsonb(t)::text FROM app_user t ORDER BY 1", String.class);
    }
}
