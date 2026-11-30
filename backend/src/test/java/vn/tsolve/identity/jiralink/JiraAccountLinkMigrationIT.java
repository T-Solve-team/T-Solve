package vn.tsolve.identity.jiralink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;

/** AC-001.79: changeset 059 on a company database where one Account already has several Jira links. */
class JiraAccountLinkMigrationIT {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.xml";
    private static final String CHANGESET = "059-identity-jira-account-links-one-per-account";

    private static JdbcTemplate jdbc;
    private static UUID lan;
    private static UUID minh;

    @BeforeAll
    static void migrateASeededDatabase() throws Exception {
        DataSource dataSource = TwoTenantDatabases.emptyDatabase("jira_link_one_per_account");
        jdbc = new JdbcTemplate(dataSource);
        try (var connection = dataSource.getConnection();
                var liquibase =
                        new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), new JdbcConnection(connection))) {
            int before = 0;
            for (var change : liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression())) {
                if (change.getId().equals(CHANGESET)) break;
                before++;
            }
            liquibase.update(before, new Contexts(), new LabelExpression());
            seed();
            liquibase.update(new Contexts(), new LabelExpression());
        }
    }

    private static void seed() {
        lan = account("lan@acme.example");
        minh = account("minh@acme.example");
        link("jira-old", lan, "2026-11-01T08:00:00Z");
        link("jira-new", lan, "2026-11-05T08:00:00Z");
        link("jira-mid", lan, "2026-11-03T08:00:00Z");
        link("jira-minh", minh, "2026-11-02T08:00:00Z");
    }

    private static UUID account(String email) {
        return jdbc.queryForObject(
                "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, 'X', 'ACTIVE', now()) "
                        + "RETURNING id",
                UUID.class,
                email);
    }

    private static void link(String tracker, UUID account, String linkedAt) {
        jdbc.update(
                "INSERT INTO jira_account_links (tracker_account_id, account_id, linked_at) VALUES (?, ?, ?)",
                tracker,
                account,
                Timestamp.from(Instant.parse(linkedAt)));
    }

    @Test
    void keepsOnlyTheMostRecentLinkOfEachAccount_AC_001_79() {
        assertThat(jdbc.queryForList(
                        "SELECT tracker_account_id, account_id FROM jira_account_links ORDER BY tracker_account_id"))
                .extracting(row -> row.get("tracker_account_id"), row -> row.get("account_id"))
                .containsExactly(tuple("jira-minh", minh), tuple("jira-new", lan));
    }

    @Test
    void refusesASecondLinkForOneAccount_AC_001_79() {
        assertThatThrownBy(() -> link("jira-other", minh, "2026-11-30T08:00:00Z"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
