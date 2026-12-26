package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.SignInActivity;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.identity.signin.port.InMemoryWorkspaceLookup;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceRef;

/**
 * AC-001.85, AC-001.86: the sign-in activity of one Workspace. Not {@code @Transactional}: the port is called with no
 * Workspace bound, so it must bind the asked one itself.
 */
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
class WorkspaceSignInActivityIT {

    private static final String FULL_NAME = "Grace Signedin";
    private static final String DOMAIN = "signin-activity.test";

    // whole microseconds: PostgreSQL keeps no more
    private static final Instant SINCE = Instant.parse("2026-06-01T08:00:00.123456Z");
    private static final Instant JUST_BEFORE = SINCE.minusNanos(1_000);
    private static final Instant LATER = SINCE.plus(Duration.ofDays(1));
    private static final Instant NEWEST = SINCE.plus(Duration.ofDays(2));
    private static final Instant FIRST_SIGN_IN = SINCE.minus(Duration.ofDays(90));

    @TestConfiguration(proxyBeanMethods = false)
    static class Workspaces {

        @Bean
        @Primary
        InMemoryWorkspaceLookup signInActivityWorkspaces() {
            return new InMemoryWorkspaceLookup();
        }
    }

    @Autowired
    private WorkspaceAccountReader reader;

    @Autowired
    private TenantScope scope;

    @Autowired
    private InMemoryWorkspaceLookup workspaces;

    private final List<UUID> seeded = new ArrayList<>();

    @BeforeEach
    void forgetOtherSignIns() {
        // the tenant databases are shared by the ITs of this run; a leftover sign-in would change the answers
        TwoTenantDatabases.tenantA().update("UPDATE app_user SET last_sign_in_at = NULL");
        TwoTenantDatabases.tenantB().update("UPDATE app_user SET last_sign_in_at = NULL");
    }

    @AfterEach
    void cleanUp() {
        workspaces.reset();
        seeded.clear();
        TwoTenantDatabases.tenantA().update("DELETE FROM app_user WHERE email LIKE '%@" + DOMAIN + "'");
        TwoTenantDatabases.tenantB().update("DELETE FROM app_user WHERE email LIKE '%@" + DOMAIN + "'");
    }

    @Test
    void answersTheLatestSignInAndTheCountSince_AC_001_85() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        account(acme, 1, AccountStatus.ACTIVE, JUST_BEFORE);
        account(acme, 2, AccountStatus.ACTIVE, SINCE);
        account(acme, 3, AccountStatus.ACTIVE, NEWEST);
        account(acme, 4, AccountStatus.ACTIVE, null);

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.of(NEWEST), 2));
    }

    @Test
    void stillAnswersTheLatestSignInWhenNoneIsSince_AC_001_85() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        account(acme, 11, AccountStatus.ACTIVE, SINCE.minus(Duration.ofDays(10)));
        account(acme, 12, AccountStatus.ACTIVE, JUST_BEFORE);

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.of(JUST_BEFORE), 0));
    }

    @Test
    void countsAccountsOfEveryStatus_AC_001_85() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        int number = 20;
        for (AccountStatus status : AccountStatus.values()) {
            account(acme, ++number, status, status == AccountStatus.DEACTIVATED ? NEWEST : LATER);
        }

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.of(NEWEST), AccountStatus.values().length));
    }

    @Test
    void answersNothingAndZeroWithoutSignIns_AC_001_85() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        account(acme, 31, AccountStatus.ACTIVE, null);
        account(acme, 32, AccountStatus.DEACTIVATED, null);

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.empty(), 0));
    }

    @Test
    void readsOnlyTheAskedWorkspace_AC_001_85() {
        account(TwoTenantDatabases.tenantA(), 41, AccountStatus.ACTIVE, LATER);
        account(TwoTenantDatabases.tenantB(), 42, AccountStatus.ACTIVE, NEWEST);
        account(TwoTenantDatabases.tenantB(), 43, AccountStatus.ACTIVE, SINCE);
        SignInActivity ofAcme = new SignInActivity(Optional.of(LATER), 1);
        SignInActivity ofBeta = new SignInActivity(Optional.of(NEWEST), 2);
        assertThat(catchThrowable(scope::currentWorkspaceId)).isInstanceOf(IllegalStateException.class);

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE)).isEqualTo(ofAcme);
        assertThat(reader.signInActivity(TwoTenantDatabases.BETA, SINCE)).isEqualTo(ofBeta);
        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE)).isEqualTo(ofAcme);
    }

    @Test
    void unreadableWorkspaceThrowsWithoutAccountData_AC_001_86() {
        account(TwoTenantDatabases.tenantA(), 51, AccountStatus.ACTIVE, NEWEST);
        account(TwoTenantDatabases.tenantB(), 52, AccountStatus.ACTIVE, NEWEST);
        // the readable Workspace answers first, so a method that always throws does not pass this test
        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.of(NEWEST), 1));

        Throwable thrown = catchThrowable(() -> reader.signInActivity(UUID.randomUUID(), SINCE));

        assertThat(thrown).isInstanceOf(RuntimeException.class);
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            assertThat(current.toString()).doesNotContain(DOMAIN, FULL_NAME);
            for (UUID id : seeded) {
                assertThat(current.toString()).doesNotContain(id.toString());
            }
        }
    }

    @Test
    void answersForASuspendedWorkspace_AC_001_85() {
        WorkspaceRef acme = InMemoryWorkspaceLookup.ACME;
        workspaces.replace(new WorkspaceRef(
                acme.id(),
                acme.siteHost(),
                acme.googleDomain(),
                WorkspaceRef.Status.SUSPENDED,
                acme.slug(),
                acme.organizationId()));
        account(TwoTenantDatabases.tenantA(), 61, AccountStatus.ACTIVE, NEWEST);
        account(TwoTenantDatabases.tenantA(), 62, AccountStatus.ACTIVE, JUST_BEFORE);

        assertThat(reader.signInActivity(TwoTenantDatabases.ACME, SINCE))
                .isEqualTo(new SignInActivity(Optional.of(NEWEST), 1));
    }

    private void account(JdbcTemplate db, int number, AccountStatus status, Instant lastSignIn) {
        UUID id = new UUID(618, number);
        seeded.add(id);
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,first_sign_in_at,last_sign_in_at)"
                        + " VALUES (?,?,?,?,now(),?,?)",
                id,
                "account" + number + "@" + DOMAIN,
                FULL_NAME,
                status.name(),
                lastSignIn == null ? null : FIRST_SIGN_IN.atOffset(ZoneOffset.UTC),
                lastSignIn == null ? null : lastSignIn.atOffset(ZoneOffset.UTC));
    }
}
