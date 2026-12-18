package vn.tsolve.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;

@Entity
@Table(name = "notification")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "notification_id")
    private UUID id;

    @Column(name = "recipient_account_id", nullable = false)
    private UUID recipientAccountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false)
    private NotificationTargetType targetType;

    @Column(name = "target_id", nullable = false)
    private String targetId;

    @Column(name = "target_title", nullable = false, length = 255)
    private String targetTitle;

    @Column(name = "target_key")
    private String targetKey;

    @Column(name = "jira_issue_key")
    private String jiraIssueKey;

    @Column(name = "project_name")
    private String projectName;

    @Column(length = 1000)
    private String text;

    @Column(name = "event_key")
    private String eventKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    protected Notification() {}

    public Notification(
            UUID id,
            UUID recipientAccountId,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey,
            Instant createdAt) {
        this.id = id;
        this.recipientAccountId = recipientAccountId;
        this.type = type;
        this.targetType = target.targetType();
        this.targetId = target.targetId();
        this.targetTitle = target.title();
        this.targetKey = target.key();
        this.jiraIssueKey = target.jiraIssueKey();
        this.projectName = target.projectName();
        this.text = text;
        this.eventKey = eventKey;
        this.createdAt = createdAt;
    }

    public Notification(
            UUID id,
            UUID recipientAccountId,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey,
            Instant createdAt,
            Instant readAt) {
        this(id, recipientAccountId, type, target, text, eventKey, createdAt);
        this.readAt = readAt;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public UUID getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getRecipientAccountId() {
        return recipientAccountId;
    }

    public NotificationType getType() {
        return type;
    }

    public NotificationTarget getTarget() {
        return new NotificationTarget(targetType, targetId, targetTitle, targetKey, jiraIssueKey, projectName);
    }

    public String getText() {
        return text;
    }
}
