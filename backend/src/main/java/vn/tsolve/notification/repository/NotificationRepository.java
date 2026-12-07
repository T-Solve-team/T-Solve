package vn.tsolve.notification.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
                .query(NotificationRepository::map)
                .optional();
    }

    /** Newest first, the UUID breaking ties of the creation time (AC-003.1). */
    public List<Notification> findPage(UUID recipientId, boolean unreadOnly, int limit, long offset) {
        return jdbc.sql("""
                        SELECT * FROM notification
                        WHERE recipient_account_id = :recipientId AND (NOT :unreadOnly OR read_at IS NULL)
                        ORDER BY created_at DESC, notification_id DESC
                        LIMIT :limit OFFSET :offset
                        """)
                .param("recipientId", recipientId)
                .param("unreadOnly", unreadOnly)
                .param("limit", limit)
                .param("offset", offset)
                .query(NotificationRepository::map)
                .list();
    }

    public long count(UUID recipientId, boolean unreadOnly) {
        return jdbc.sql("""
                        SELECT count(*) FROM notification
                        WHERE recipient_account_id = :recipientId AND (NOT :unreadOnly OR read_at IS NULL)
                        """)
                .param("recipientId", recipientId)
                .param("unreadOnly", unreadOnly)
                .query(Long.class)
                .single();
    }

    /** Conditional write: only an unread row of the recipient changes, so the first read time survives (AC-003.5). */
    public Map<UUID, Integer> markRead(UUID notificationId, UUID recipientId) {
        return changedByRecipient(jdbc.sql("""
                        WITH changed AS (
                            UPDATE notification SET read_at = now()
                            WHERE notification_id = :id AND recipient_account_id = :recipientId AND read_at IS NULL
                            RETURNING recipient_account_id)
                        SELECT recipient_account_id, count(*) AS changed FROM changed GROUP BY recipient_account_id
                        """).param("id", notificationId).param("recipientId", recipientId));
    }

    /** Unread rows per Account, with 0 for an Account that has none; one query for all of them. */
    public Map<UUID, Long> unreadCounts(Collection<UUID> recipientIds) {
        Map<UUID, Long> counts = new HashMap<>();
        recipientIds.forEach(id -> counts.put(id, 0L));
        if (recipientIds.isEmpty()) {
            return counts;
        }
        jdbc.sql("""
                        SELECT recipient_account_id, count(*) AS unread FROM notification
                        WHERE recipient_account_id IN (:recipientIds) AND read_at IS NULL
                        GROUP BY recipient_account_id
                        """).param("recipientIds", recipientIds).query(row -> {
            counts.put(row.getObject("recipient_account_id", UUID.class), row.getLong("unread"));
        });
        return counts;
    }

    public boolean existsFor(UUID notificationId, UUID recipientId) {
        return jdbc.sql("""
                        SELECT count(*) FROM notification
                        WHERE notification_id = :id AND recipient_account_id = :recipientId
                        """)
                        .param("id", notificationId)
                        .param("recipientId", recipientId)
                        .query(Long.class)
                        .single()
                > 0;
    }

    /** The rows this call changed per recipient; rows a racing call changed first are not counted twice. */
    public Map<UUID, Integer> markAllRead(UUID recipientId) {
        return changedByRecipient(jdbc.sql("""
                        WITH changed AS (
                            UPDATE notification SET read_at = now()
                            WHERE recipient_account_id = :recipientId AND read_at IS NULL
                            RETURNING recipient_account_id)
                        SELECT recipient_account_id, count(*) AS changed FROM changed GROUP BY recipient_account_id
                        """).param("recipientId", recipientId));
    }

    /** Strictly older rows only, so a row created exactly at the cutoff stays. Returns who lost an unread row. */
    public Set<UUID> deleteCreatedBefore(Instant cutoff) {
        Set<UUID> unreadOwners = new HashSet<>();
        jdbc.sql("""
                        WITH deleted AS (
                            DELETE FROM notification WHERE created_at < :cutoff
                            RETURNING recipient_account_id, read_at)
                        SELECT DISTINCT recipient_account_id FROM deleted WHERE read_at IS NULL
                        """).param("cutoff", cutoff.atOffset(ZoneOffset.UTC)).query(row -> {
            unreadOwners.add(row.getObject("recipient_account_id", UUID.class));
        });
        return unreadOwners;
    }

    private static Map<UUID, Integer> changedByRecipient(JdbcClient.StatementSpec statement) {
        Map<UUID, Integer> changed = new HashMap<>();
        statement.query(row -> {
            changed.put(row.getObject("recipient_account_id", UUID.class), row.getInt("changed"));
        });
        return changed;
    }

    private static Notification map(ResultSet row, int index) throws SQLException {
        var readAt = row.getObject("read_at", OffsetDateTime.class);
        return new Notification(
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
                row.getObject("created_at", OffsetDateTime.class).toInstant(),
                readAt == null ? null : readAt.toInstant());
    }
}
