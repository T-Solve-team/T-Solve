package vn.tsolve.chatbot.answer.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The links of Ask T-Solve conversations to issues, and the answers behind them (jira-app STORY-010, STORY-015). */
@Repository
public class AskConversationLinkRepository {

    public record LogRow(String question, Instant askedAt, String outcome, String answerText, String citations) {}

    private final NamedParameterJdbcTemplate jdbc;

    public AskConversationLinkRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasAnswers(UUID conversationId, UUID projectId) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject("""
                select exists (select 1 from chatbot_answer
                               where conversation_id = :conversation and project_id = :project
                                 and source = 'JIRA_APP')
                """, Map.of("conversation", conversationId, "project", projectId), Boolean.class));
    }

    public void link(UUID conversationId, String issueKey) {
        jdbc.update("""
                insert into ask_conversation_issue (conversation_id, jira_issue_key) values (:conversation, :key)
                on conflict do nothing
                """, Map.of("conversation", conversationId, "key", issueKey));
    }

    public boolean hasLog(String issueKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from ask_conversation_issue where jira_issue_key = :key)",
                Map.of("key", issueKey),
                Boolean.class));
    }

    public List<LogRow> logOf(String issueKey) {
        return jdbc.query(
                """
                select a.question, a.created_at, a.outcome, a.answer_text, a.citations::text as citations
                from ask_conversation_issue l
                join chatbot_answer a on a.conversation_id = l.conversation_id and a.source = 'JIRA_APP'
                where l.jira_issue_key = :key
                order by a.created_at, a.chatbot_answer_id
                """,
                Map.of("key", issueKey),
                (rs, row) -> new LogRow(
                        rs.getString("question"),
                        rs.getObject("created_at", Timestamp.class).toInstant(),
                        rs.getString("outcome"),
                        rs.getString("answer_text"),
                        rs.getString("citations")));
    }
}
