package vn.tsolve.triage;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import vn.tsolve.identity.TwoTenantDatabases;

class ClosedIssuesMigrationIT {

    private static final String PROJECT = "00000000-0000-4000-8000-000000000001";
    private static final String OTHER_PROJECT = "00000000-0000-4000-8000-000000000002";

    @Test
    void closesTheIssuesJiraRecordedAsDone_AC_007_4_BUG_590() throws Exception {
        String changeset = new ClassPathResource("db/changelog/changes/094-triage-closed-issues.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String schema = "mig094_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = TwoTenantDatabases.main().getDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                statement.execute("SET search_path TO " + schema);
                statement.execute("CREATE TABLE issue_embedding (jira_issue_key TEXT, project_id UUID,"
                        + " is_open BOOLEAN NOT NULL DEFAULT TRUE, updated_at TIMESTAMPTZ)");
                statement.execute(
                        "CREATE TABLE jira_issue_done_state (jira_issue_key TEXT, project_id UUID, done BOOLEAN)");
                statement.execute("INSERT INTO issue_embedding (jira_issue_key, project_id) VALUES"
                        + " ('IT-1', '%1$s'), ('IT-2', '%1$s'), ('IT-3', '%1$s'), ('IT-4', '%1$s')".formatted(PROJECT));
                // IT-1 is Done, IT-2 was reopened, IT-3 was never seen, IT-4 is Done only in another Project.
                statement.execute("INSERT INTO jira_issue_done_state (jira_issue_key, project_id, done) VALUES"
                        + " ('IT-1', '%1$s', true), ('IT-2', '%1$s', false), ('IT-4', '%2$s', true)"
                                .formatted(PROJECT, OTHER_PROJECT));

                statement.execute(changeset);

                assertThat(openIssues(statement)).containsExactly("IT-2", "IT-3", "IT-4");
            } finally {
                statement.execute("RESET search_path");
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static List<String> openIssues(Statement statement) throws Exception {
        List<String> keys = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery(
                "SELECT jira_issue_key FROM issue_embedding WHERE is_open ORDER BY jira_issue_key")) {
            while (rows.next()) {
                keys.add(rows.getString(1));
            }
        }
        return keys;
    }
}
