package vn.tsolve.project;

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

class ProjectAssistHistoryMigrationIT {

    @Test
    void startsTheHistoryOfActiveProjectsWithAssistOnOnly_AC_022_9() throws Exception {
        String changeset = new ClassPathResource("db/changelog/changes/092-project-assist-history.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String schema = "mig092_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = TwoTenantDatabases.main().getDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                statement.execute("SET search_path TO " + schema);
                statement.execute("CREATE TABLE project (public_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),"
                        + " jira_project_key TEXT, status TEXT, assist_enabled BOOLEAN)");
                statement.execute("INSERT INTO project (jira_project_key, status, assist_enabled) VALUES"
                        + " ('ON', 'ACTIVE', true), ('OFF', 'ACTIVE', false), ('GONE', 'REMOVED', true)");

                // The "--" lines (changeset header, comments, rollback) are SQL comments here.
                statement.execute(changeset);

                assertThat(keys(statement, "assist_first_enabled_at IS NOT NULL"))
                        .containsExactly("ON");
                assertThat(keys(statement, "assist_first_enabled_at IS NULL")).containsExactly("GONE", "OFF");
            } finally {
                statement.execute("RESET search_path");
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static List<String> keys(Statement statement, String condition) throws Exception {
        List<String> keys = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery(
                "SELECT jira_project_key FROM project WHERE " + condition + " ORDER BY jira_project_key")) {
            while (rows.next()) {
                keys.add(rows.getString(1));
            }
        }
        return keys;
    }
}
