package vn.tsolve.tracker.entity;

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
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.TimelineEventType;

/** Append-only Issue Assist timeline event belonging to one {@link SuggestionResult} (TR8, AC-021.6). */
@Entity
@Table(name = "issue_assist_event")
public class IssueAssistEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "issue_assist_event_id")
    private UUID id;

    @Column(name = "suggestion_id", nullable = false, updatable = false)
    private UUID suggestionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false)
    private TimelineEventType eventType;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, updatable = false)
    private ActorType actorType;

    @Column(name = "actor_account_id", updatable = false)
    private UUID actorAccountId;

    @Column(name = "resolver_id", updatable = false)
    private UUID resolverId;

    @Column(name = "previous_resolver_id", updatable = false)
    private UUID previousResolverId;

    @Column(name = "reason", updatable = false)
    private String reason;

    @Column(name = "text", updatable = false)
    private String text;

    @Column(name = "dedupe_key", updatable = false)
    private String dedupeKey;

    protected IssueAssistEvent() {}

    public IssueAssistEvent(
            UUID suggestionId,
            TimelineEventType eventType,
            Instant occurredAt,
            ActorType actorType,
            UUID actorAccountId,
            UUID resolverId,
            UUID previousResolverId,
            String reason,
            String text,
            String dedupeKey) {
        this.suggestionId = suggestionId;
        this.eventType = eventType;
        this.occurredAt = occurredAt;
        this.actorType = actorType;
        this.actorAccountId = actorAccountId;
        this.resolverId = resolverId;
        this.previousResolverId = previousResolverId;
        this.reason = reason;
        this.text = text;
        this.dedupeKey = dedupeKey;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSuggestionId() {
        return suggestionId;
    }

    public TimelineEventType getEventType() {
        return eventType;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public ActorType getActorType() {
        return actorType;
    }

    public UUID getActorAccountId() {
        return actorAccountId;
    }

    public UUID getResolverId() {
        return resolverId;
    }

    public UUID getPreviousResolverId() {
        return previousResolverId;
    }

    public String getReason() {
        return reason;
    }

    public String getText() {
        return text;
    }

    public String getDedupeKey() {
        return dedupeKey;
    }
}
