package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.WorkspaceCatalog;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            // the mock WorkspaceCatalog below makes PlatformWorkspaceLookup require the template
            "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.tsolve.test",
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

    @Autowired
    private AccountRepository accounts;

    // Not a bean in this context (no tsolve.registry.url), so a mock stands in; Boot 3.3 provides @MockBean.
    @MockBean
    private WorkspaceCatalog catalog;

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

    @Test
    @DisplayName("AC-010.1 creates the Account and its Admin Role in the bound Workspace's database only")
    void createsTheAccountAndAdminRoleInTheBoundDatabaseOnly_AC_010_1() {
        UUID id = create(TwoTenantDatabases.ACME, " Lan.Tran@First-Admin.Test ");

        JdbcTemplate a = TwoTenantDatabases.tenantA();
        assertThat(id).isNotNull();
        List<java.util.Map<String, Object>> rows =
                a.queryForList("SELECT * FROM app_user WHERE email = 'lan.tran@first-admin.test'");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .containsEntry("id", id)
                .containsEntry("status", "ACTIVE")
                .containsEntry("full_name", "")
                .containsEntry("first_sign_in_at", null)
                .containsEntry("last_sign_in_at", null)
                .containsEntry("keycloak_sub", null);
        assertThat(a.queryForList("SELECT role FROM user_role WHERE user_id = ?", String.class, id))
                .containsExactly("ADMIN");
        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> accounts.findByEmail("lan.tran@first-admin.test")))
                .hasValueSatisfying(account -> assertThat(account.getId()).isEqualTo(id));
        assertThat(TwoTenantDatabases.tenantB()
                        .queryForObject(
                                "SELECT count(*) FROM app_user WHERE email = 'lan.tran@first-admin.test'",
                                Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("AC-010.2 leaves neither the Account nor the Role when the Role row cannot be written")
    void leavesNeitherAccountNorRoleWhenTheRoleRowFails_AC_010_2() {
        JdbcTemplate a = TwoTenantDatabases.tenantA();
        Integer rolesBefore = a.queryForObject("SELECT count(*) FROM user_role", Integer.class);
        a.execute("CREATE OR REPLACE FUNCTION fail_role_insert() RETURNS trigger AS $$ BEGIN "
                + "RAISE EXCEPTION 'role insert refused by the test'; END $$ LANGUAGE plpgsql");
        a.execute("CREATE TRIGGER fail_role_insert_trg BEFORE INSERT ON user_role "
                + "FOR EACH ROW EXECUTE FUNCTION fail_role_insert()");
        try {
            assertThatThrownBy(() -> create(TwoTenantDatabases.ACME, "rollback@first-admin.test"))
                    .isInstanceOf(RuntimeException.class)
                    .isNotInstanceOf(UnsupportedOperationException.class);
        } finally {
            a.execute("DROP TRIGGER IF EXISTS fail_role_insert_trg ON user_role");
            a.execute("DROP FUNCTION IF EXISTS fail_role_insert()");
        }

        assertThat(a.queryForObject(
                        "SELECT count(*) FROM app_user WHERE email = 'rollback@first-admin.test'", Integer.class))
                .isZero();
        assertThat(a.queryForObject("SELECT count(*) FROM user_role", Integer.class))
                .isEqualTo(rolesBefore);
    }

    @Test
    @DisplayName("AC-010.3 creates nothing in either database when nothing or another Workspace is bound")
    void createsNothingWhenNoneOrAnotherWorkspaceIsBound_AC_010_3() {
        assertThatThrownBy(() -> creator.createFirstAdmin(TwoTenantDatabases.ACME, "unbound@first-admin.test"))
                .isExactlyInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> scope.runIn(
                        TwoTenantDatabases.BETA,
                        () -> creator.createFirstAdmin(TwoTenantDatabases.ACME, "unbound@first-admin.test")))
                .isExactlyInstanceOf(IllegalStateException.class);

        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            assertThat(db.queryForObject(
                            "SELECT count(*) FROM app_user WHERE email = 'unbound@first-admin.test'", Integer.class))
                    .isZero();
        }
    }

    @Test
    @DisplayName("AC-010.5 refuses an email whose Account exists in a different case and changes nothing")
    void refusesAnEmailThatExistsInAnotherCaseAndChangesNothing_AC_010_5() {
        JdbcTemplate a = TwoTenantDatabases.tenantA();
        insert(a, new UUID(529, 6), "dup@first-admin.test", "ACTIVE", "null");
        List<String> accountsBefore = snapshot(a);
        List<String> rolesBefore = a.queryForList("SELECT to_jsonb(t)::text FROM user_role t ORDER BY 1", String.class);

        assertThatThrownBy(() -> create(TwoTenantDatabases.ACME, "DUP@First-Admin.Test"))
                .isExactlyInstanceOf(BusinessRuleException.class)
                .satisfies(thrown ->
                        assertThat(((BusinessRuleException) thrown).getField()).isEqualTo("email"));

        assertThat(snapshot(a)).isEqualTo(accountsBefore);
        assertThat(a.queryForList("SELECT to_jsonb(t)::text FROM user_role t ORDER BY 1", String.class))
                .isEqualTo(rolesBefore);
    }

    @Test
    @DisplayName("AC-010.6 creates the first Admin without claiming the email in the catalog")
    void createsTheFirstAdminWithoutClaimingTheEmail_AC_010_6() {
        UUID id = create(TwoTenantDatabases.ACME, "claimless@first-admin.test");

        assertThat(id).isNotNull();
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject("SELECT count(*) FROM app_user WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
        verify(catalog, never()).claimEmail(any());
    }

    @Test
    @DisplayName("AC-010.7 creates no credential and logs or throws no email")
    void createsNoCredentialAndLeaksNoEmail_AC_010_7(CapturedOutput output) {
        JdbcTemplate a = TwoTenantDatabases.tenantA();
        insert(a, new UUID(529, 7), "taken-seat@first-admin.test", "ACTIVE", "null");
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();
        java.util.Map<String, Integer> before = rowCounts(a);

        UUID id = create(TwoTenantDatabases.ACME, "fresh-admin@first-admin.test");
        BusinessRuleException duplicate = catchThrowableOfType(
                () -> create(TwoTenantDatabases.ACME, "taken-seat@first-admin.test"), BusinessRuleException.class);
        BusinessRuleException invalid = catchThrowableOfType(
                () -> create(TwoTenantDatabases.ACME, "no-at-sign.first-admin.test"), BusinessRuleException.class);

        assertThat(id).isNotNull();
        assertThat(duplicate).isNotNull();
        assertThat(invalid).isNotNull();
        for (BusinessRuleException refusal : List.of(duplicate, invalid)) {
            assertThat(refusal.getMessage() + refusal.getParams())
                    .doesNotContain("first-admin.test")
                    .doesNotContain("taken-seat")
                    .doesNotContain("no-at-sign");
        }
        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain("first-admin.test")
                .doesNotContain("fresh-admin")
                .doesNotContain("taken-seat")
                .doesNotContain("no-at-sign");
        java.util.Map<String, Integer> after = rowCounts(a);
        java.util.Map<String, Integer> expected = new java.util.TreeMap<>(before);
        expected.merge("app_user", 1, Integer::sum);
        expected.merge("user_role", 1, Integer::sum);
        assertThat(after).isEqualTo(expected);
        assertThat(a.queryForObject("SELECT keycloak_sub FROM app_user WHERE id = ?", String.class, id))
                .isNull();
    }

    private UUID create(UUID workspaceId, String email) {
        return scope.runIn(workspaceId, () -> creator.createFirstAdmin(workspaceId, email));
    }

    private static java.util.Map<String, Integer> rowCounts(JdbcTemplate db) {
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        for (String table : db.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public' "
                        + "AND table_type = 'BASE TABLE'",
                String.class)) {
            counts.put(table, db.queryForObject("SELECT count(*) FROM \"" + table + "\"", Integer.class));
        }
        return counts;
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
