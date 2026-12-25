package vn.tsolve.identity.jiralink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.SignInTestFixtures;

/**
 * The shape of {@code jira_account_links} in a company database (AC-001.77 to AC-001.79).
 */
@SpringBootTest
@Import(TwoTenantDatabases.class)
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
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
class JiraAccountLinkRepositoryIT {

    @BeforeEach
    void clean() {
        TwoTenantDatabases.tenantA().update("TRUNCATE jira_account_links");
        TwoTenantDatabases.tenantA().update("TRUNCATE app_user CASCADE");
    }

    @Test
    @DisplayName("AC-001.79 jira_account_links has no workspace_id column and tracker_account_id is unique")
    void hasNoWorkspaceIdAndTrackerAccountIdIsUnique_AC_001_79() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();

        List<String> columns = db.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_schema = current_schema() AND table_name = 'jira_account_links'",
                String.class);

        assertThat(columns)
                .as("the table exists with its columns")
                .contains("id", "tracker_account_id", "account_id", "linked_at");
        assertThat(columns).as("one database per Workspace: no workspace_id").doesNotContain("workspace_id");

        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        for (UUID account : List.of(first, second)) {
            db.update(
                    "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, 'X', 'ACTIVE', now())",
                    account,
                    account + "@acme.example");
        }
        String insert =
                "INSERT INTO jira_account_links (tracker_account_id, account_id, linked_at) " + "VALUES (?, ?, now())";
        db.update(insert, "jira-acct-1", first);

        assertThatThrownBy(() -> db.update(insert, "jira-acct-1", second))
                .as("the database refuses a second row for one tracker account")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(db.queryForObject("SELECT count(*) FROM jira_account_links", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-001.77 reads the link of one tracker account, and nothing for another")
    void readsTheLinkOfOneTrackerAccount_AC_001_77_AC_001_83() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID account = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, 'X', 'ACTIVE', now())",
                account,
                account + "@acme.example");
        Instant linkedAt = Instant.parse("2026-11-17T08:00:00Z");
        JiraAccountLinkRepository links = new JiraAccountLinkRepository(db);
        links.upsert(new JiraAccountLink("jira-acct-1", account, linkedAt));

        assertThat(links.find("jira-acct-1")).contains(new JiraAccountLink("jira-acct-1", account, linkedAt));
        assertThat(links.find("jira-acct-2")).isEmpty();
        assertThat(links.trackerAccountId(account)).as("AC-001.83").contains("jira-acct-1");
        assertThat(links.trackerAccountId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void replacesLinksInOneTransaction_AC_001_79() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID account = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        for (UUID id : List.of(account, other)) {
            db.update(
                    "INSERT INTO app_user (id, email, status, created_at) VALUES (?, ?, 'ACTIVE', now())",
                    id,
                    id + "@acme.example");
        }
        var links = new JiraAccountLinkRepository(db);
        var transaction = new TransactionTemplate(new JdbcTransactionManager(db.getDataSource()));
        Instant linkedAt = Instant.parse("2026-12-08T00:00:00Z");
        var original = new JiraAccountLink("original", account, linkedAt);
        var replacement = new JiraAccountLink("replacement", account, linkedAt);
        links.upsert(original);
        links.upsert(new JiraAccountLink("replacement", other, linkedAt));

        assertThatThrownBy(() -> transaction.executeWithoutResult(
                        ignored -> links.upsert(new JiraAccountLink("x".repeat(129), account, linkedAt))))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(links.find("original")).contains(original);

        transaction.executeWithoutResult(ignored -> links.upsert(replacement));
        assertThat(links.find("original")).isEmpty();
        assertThat(links.find("replacement")).contains(replacement);
    }

    @Test
    @DisplayName("AC-001.78 reads the linked account ids of several tracker accounts, a deactivated account too")
    void readsTheLinkedAccountIdsOfSeveralTrackerAccounts_AC_001_78() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID active = UUID.randomUUID();
        UUID deactivated = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, 'A', 'ACTIVE', now())",
                active,
                active + "@acme.example");
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, 'D', 'DEACTIVATED', now())",
                deactivated,
                deactivated + "@acme.example");
        JiraAccountLinkRepository links = new JiraAccountLinkRepository(db);
        links.upsert(new JiraAccountLink("jira-a", active, Instant.parse("2026-11-18T08:00:00Z")));
        links.upsert(new JiraAccountLink("jira-d", deactivated, Instant.parse("2026-11-18T08:00:00Z")));

        assertThat(links.accountIds(List.of("jira-a", "jira-d", "jira-unknown")))
                .containsOnly(Map.entry("jira-a", active), Map.entry("jira-d", deactivated));
        assertThat(links.accountIds(List.of())).isEmpty();
    }
}
