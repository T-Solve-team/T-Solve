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
import vn.tsolve.tracker.dto.AnswerKind;

/**
 * One answer link of an Automatic comment (STORY-016, STORY-017): only the SHA-256 hash of the raw token is stored
 * (AC-017.5). {@code used_at} and {@code expired_at} change only through the conditional updates of
 * {@code IssueAnswerTokenRepository}, so two tabs at once claim one token at most (edge row 109).
 */
@Entity
@Table(name = "issue_answer_token")
public class IssueAnswerToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "issue_answer_token_id")
    private UUID id;

    @Column(name = "suggestion_id", nullable = false, updatable = false)
    private UUID suggestionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    private AnswerKind kind;

    @Column(name = "token_hash", nullable = false, updatable = false)
    private String tokenHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "used_at", insertable = false, updatable = false)
    private Instant usedAt;

    @Column(name = "expired_at", insertable = false, updatable = false)
    private Instant expiredAt;

    protected IssueAnswerToken() {}

    public IssueAnswerToken(UUID suggestionId, AnswerKind kind, String tokenHash, Instant createdAt) {
        this.suggestionId = suggestionId;
        this.kind = kind;
        this.tokenHash = tokenHash;
        this.createdAt = createdAt;
    }

    /** Neither used nor expired; the outcome and the Issue's Jira status are checked by the caller. */
    public boolean isUnused() {
        return usedAt == null && expiredAt == null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getSuggestionId() {
        return suggestionId;
    }

    public AnswerKind getKind() {
        return kind;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getExpiredAt() {
        return expiredAt;
    }
}
