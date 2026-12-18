package vn.tsolve.project.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.project.dto.ProjectResponse;
import vn.tsolve.project.entity.ProjectStatus;

@Repository
public class ProjectLinkRepository {
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public ProjectLinkRepository(NamedParameterJdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public Optional<ProjectResponse> readProject(UUID projectId) {
        return jdbc
                .query(
                        """
                        SELECT p.public_id, d.public_id AS department_public_id, p.jira_project_key,
                               p.done_status::text AS done_status, p.review_range, p.status
                        FROM project p LEFT JOIN department d ON d.department_id = p.department_id
                        WHERE p.public_id = :id
                        """,
                        Map.of("id", projectId),
                        (rs, rowNum) -> new ProjectResponse(
                                rs.getObject("public_id", UUID.class),
                                rs.getObject("department_public_id", UUID.class),
                                rs.getString("jira_project_key"),
                                readDoneStatusIds(rs.getString("done_status")),
                                rs.getInt("review_range"),
                                status(rs.getString("status"))))
                .stream()
                .findFirst();
    }

    /** Through the enum, so an unknown stored value fails as 500 MSG06 instead of reaching the client (D72). */
    private static String status(String stored) {
        return ProjectStatus.valueOf(stored).name();
    }

    private List<String> readDoneStatusIds(String json) {
        if (json == null) {
            return null;
        }
        try {
            return mapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Invalid stored Done status ids", error);
        }
    }
}
