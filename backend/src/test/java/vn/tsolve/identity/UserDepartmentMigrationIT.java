package vn.tsolve.identity;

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

class UserDepartmentMigrationIT {
    private static final String WITH_DEPARTMENT = "00000000-0000-4000-8000-000000000001";
    private static final String WITHOUT_DEPARTMENT = "00000000-0000-4000-8000-000000000002";

    @Test
    void keepsTheDepartmentEveryAccountHasNow_AC_013_30() throws Exception {
        String changeset = new ClassPathResource("db/changelog/changes/096-identity-user-department.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        String schema = "mig096_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = TwoTenantDatabases.main().getDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
            try {
                statement.execute("SET search_path TO " + schema);
                statement.execute("CREATE TABLE department (department_id BIGINT PRIMARY KEY)");
                statement.execute("CREATE TABLE app_user (id UUID PRIMARY KEY, department_id BIGINT)");
                statement.execute("INSERT INTO department VALUES (1), (2)");
                statement.execute("INSERT INTO app_user VALUES ('%s', 2), ('%s', NULL)"
                        .formatted(WITH_DEPARTMENT, WITHOUT_DEPARTMENT));

                statement.execute(changeset);

                assertThat(rows(statement)).containsExactly(WITH_DEPARTMENT + ":2");
                statement.execute("INSERT INTO user_department (user_id, department_id) VALUES ('%s', 1)"
                        .formatted(WITH_DEPARTMENT));
                statement.execute("DELETE FROM app_user WHERE id = '%s'".formatted(WITH_DEPARTMENT));
                assertThat(rows(statement)).isEmpty();
            } finally {
                statement.execute("RESET search_path");
                statement.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static List<String> rows(Statement statement) throws Exception {
        List<String> found = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery(
                "SELECT user_id || ':' || department_id FROM user_department ORDER BY department_id")) {
            while (rows.next()) {
                found.add(rows.getString(1));
            }
        }
        return found;
    }
}
