package vn.tsolve.project.repository;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The Jira issue type ids a Project supports (STORY-024); a Project without a chosen list has the default of P19. */
@Repository
public class ProjectIssueTypeRepository {
    private final JdbcTemplate jdbc;

    public ProjectIssueTypeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The chosen ids, or empty while the default applies or when no Project has the id. */
    public Optional<List<String>> find(UUID projectId) {
        return jdbc
                .query(
                        "SELECT issue_type_ids FROM project WHERE public_id = ?",
                        ProjectIssueTypeRepository::ids,
                        projectId)
                .stream()
                .filter(Objects::nonNull)
                .findFirst();
    }

    /** Stores the chosen ids, or the default when {@code ids} is {@code null}. */
    public int update(UUID projectId, List<String> ids) {
        return jdbc.update("UPDATE project SET issue_type_ids = ? WHERE public_id = ?", statement -> {
            statement.setArray(1, ids == null ? null : statement.getConnection().createArrayOf("text", ids.toArray()));
            statement.setObject(2, projectId);
        });
    }

    private static List<String> ids(ResultSet rs, int rowNum) throws SQLException {
        Array ids = rs.getArray(1);
        return ids == null ? null : List.of((String[]) ids.getArray());
    }
}
