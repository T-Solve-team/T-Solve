package vn.tsolve.notification.repository;

import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.entity.Notification;

@Repository
public class NotificationRepository {

    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Notification> insert(
            UUID recipientId, NotificationType type, NotificationTarget target, String text, String eventKey) {
        // JDBC leaves failure logging to the service; Hibernate's SQL error log can include row values.
        return jdbc.sql("""
                        INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title,
                                                  target_key, jira_issue_key, project_name, text, event_key)
                        VALUES (:recipientId, :type, :targetType, :targetId, :title, :key, :jiraIssueKey, :projectName,
                                :text, :eventKey)
                        ON CONFLICT (recipient_account_id, type, target_id, event_key)
                            WHERE event_key IS NOT NULL DO NOTHING
                        RETURNING *
                        """)
                .param("recipientId", recipientId)
                .param("type", type.name())
                .param("targetType", target.targetType().name())
                .param("targetId", target.targetId())
                .param("title", target.title())
                .param("key", target.key(), Types.VARCHAR)
                .param("jiraIssueKey", target.jiraIssueKey(), Types.VARCHAR)
                .param("projectName", target.projectName(), Types.VARCHAR)
                .param("text", text, Types.VARCHAR)
                .param("eventKey", eventKey, Types.VARCHAR)
                .query((row, index) -> new Notification(
                        row.getObject("notification_id", UUID.class),
                        row.getObject("recipient_account_id", UUID.class),
                        NotificationType.valueOf(row.getString("type")),
                        new NotificationTarget(
                                NotificationTargetType.valueOf(row.getString("target_type")),
                                row.getString("target_id"),
                                row.getString("target_title"),
                                row.getString("target_key"),
                                row.getString("jira_issue_key"),
                                row.getString("project_name")),
                        row.getString("text"),
                        row.getString("event_key"),
                        row.getObject("created_at", OffsetDateTime.class).toInstant()))
                .optional();
    }
}
