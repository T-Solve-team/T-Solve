package vn.tsolve.triage.repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.PossibleDuplicate;

@Repository
public class IssueEmbeddingRepository {
    private final JdbcTemplate jdbc;

    public IssueEmbeddingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** PostgreSQL returns xmax zero for the inserted row and nonzero for the conflict update. */
    @Transactional
    public boolean upsert(String issueKey, UUID projectId, float[] vector) {
        return jdbc.queryForObject("""
                INSERT INTO issue_embedding (jira_issue_key, project_id, embedding)
                VALUES (?, ?, CAST(? AS vector))
                ON CONFLICT (jira_issue_key) DO UPDATE
                SET embedding = EXCLUDED.embedding, project_id = EXCLUDED.project_id, updated_at = now()
                RETURNING (xmax = 0)
                """, Boolean.class, issueKey, projectId, Arrays.toString(vector));
    }

    public List<UUID> departmentIds(UUID projectId) {
        return jdbc.queryForList("""
                SELECT d.public_id
                FROM project p
                JOIN department d ON d.department_id = p.department_id
                WHERE p.public_id = ?
                """, UUID.class, projectId);
    }

    @Transactional(readOnly = true)
    public Optional<PossibleDuplicate> mostSimilarOpen(UUID projectId, String issueKey, float[] vector) {
        return jdbc
                .query(
                        """
                SELECT jira_issue_key, 1 - (embedding <=> CAST(? AS vector)) AS similarity
                FROM issue_embedding
                WHERE project_id = ? AND is_open AND jira_issue_key <> ?
                ORDER BY similarity DESC, jira_issue_key
                LIMIT 1
                """,
                        (rs, row) -> new PossibleDuplicate(rs.getString("jira_issue_key"), rs.getDouble("similarity")),
                        Arrays.toString(vector),
                        projectId,
                        issueKey)
                .stream()
                .findFirst();
    }

    // After commit the tracker's transaction can still be bound, but cannot commit another write.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void setOpen(String issueKey, boolean open) {
        jdbc.update(
                "UPDATE issue_embedding SET is_open = ?, updated_at = now() WHERE jira_issue_key = ?", open, issueKey);
    }
}
