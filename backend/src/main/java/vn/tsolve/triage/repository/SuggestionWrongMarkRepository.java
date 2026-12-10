package vn.tsolve.triage.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code suggestion_wrong_mark} (STORY-008) and the suggestion it marks, read from the tracker's table. */
@Repository
public class SuggestionWrongMarkRepository {

    /** What a wrong mark needs from {@code suggestion_result}: the Project, the solution and the raw sources. */
    public record IssueSuggestion(UUID projectId, String suggestedSolution, String sourcesUsed) {}

    private final NamedParameterJdbcTemplate jdbc;

    public SuggestionWrongMarkRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<IssueSuggestion> suggestionOf(String issueKey) {
        return jdbc
                .query(
                        "SELECT project_id, suggested_solution, sources_used::text FROM suggestion_result"
                                + " WHERE jira_issue_key = :key",
                        Map.of("key", issueKey),
                        (rs, row) -> new IssueSuggestion(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
                .stream()
                .findFirst();
    }

    public boolean markedBy(String issueKey, UUID accountId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM suggestion_wrong_mark WHERE jira_issue_key = :key AND marked_by = :by)",
                Map.of("key", issueKey, "by", accountId),
                Boolean.class));
    }

    public void insert(String issueKey, UUID ticketId, UUID markedBy, String reason, String text, Instant markedAt) {
        Map<String, Object> row = new HashMap<>();
        row.put("key", issueKey);
        row.put("ticket", ticketId);
        row.put("by", markedBy);
        row.put("reason", reason);
        row.put("text", text);
        row.put("at", Timestamp.from(markedAt));
        jdbc.update(
                "INSERT INTO suggestion_wrong_mark (jira_issue_key, ticket_id, marked_by, reason, reason_text, marked_at)"
                        + " VALUES (:key, :ticket, :by, :reason, :text, :at)",
                row);
    }

    public Set<UUID> distinctResolvers(UUID ticketId, Instant since) {
        return new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT marked_by FROM suggestion_wrong_mark"
                        + " WHERE ticket_id IN (SELECT public_id FROM ticket"
                        + " WHERE ticket_id = :ticket OR public_id = :ticket)"
                        + " AND marked_at >= :since",
                Map.of("ticket", ticketId, "since", Timestamp.from(since)),
                UUID.class));
    }
}
