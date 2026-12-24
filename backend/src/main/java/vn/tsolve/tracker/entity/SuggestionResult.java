package vn.tsolve.tracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.tsolve.tracker.dto.IssueOutcome;

/**
 * The AI Solution Suggestion of one Jira issue; the tracker creates the row when the issue is created (AC-003.1)
 * with the issue text; its suggestion job carries only the row's id (AC-011.1); its suggestion job fills sources and suggested solution with a
 * conditional update (AC-011.4,
 * {@code SuggestionResultRepository.fillSuggestion}). {@code reporter_answer} is read-only, so the insert leaves it
 * NULL; the answer is written by {@code SuggestionResultRepository.recordAnswer} (AC-017.1, AC-017.2).
 */
@Entity
@Table(name = "suggestion_result")
public class SuggestionResult {

    static final String NO_SOURCES = "[]";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "suggestion_id")
    private UUID id;

    // The Project's public_id (019-tracker-suggestion-uuid-keys).
    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "jira_issue_key", nullable = false, updatable = false)
    private String jiraIssueKey;

    // Raw JSON in the shape triage reads: [{"type", "id", "title", "similarity"}].
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sources_used", nullable = false, columnDefinition = "jsonb")
    private String sourcesUsed = NO_SOURCES;

    @Column(name = "suggested_solution", columnDefinition = "text")
    private String suggestedSolution;

    @Column(name = "issue_summary", columnDefinition = "text", updatable = false)
    private String issueSummary;

    @Column(name = "issue_description", columnDefinition = "text", updatable = false)
    private String issueDescription;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // The MSG80 comment (STORY-012), set only by SuggestionResultRepository.markCommented.
    @Column(name = "jira_comment_id", insertable = false, updatable = false)
    private String jiraCommentId;

    @Column(name = "commented_at", insertable = false, updatable = false)
    private Instant commentedAt;

    // Issue Assist outcome, countdown and classification columns (075-tracker-issue-assist), updated via repository.
    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", insertable = false, updatable = false)
    private IssueOutcome outcome;

    @Column(name = "resolver_id", insertable = false, updatable = false)
    private UUID resolverId;

    @Column(name = "duplicate_decision", insertable = false, updatable = false)
    private String duplicateDecision;

    /** Held while one Resolver's decision is being sent to Jira (BUG-582); used by the repository only. */
    @Column(name = "duplicate_claimed_until", insertable = false, updatable = false)
    private Instant duplicateClaimedUntil;

    @Column(name = "countdown_state", insertable = false, updatable = false)
    private String countdownState;

    @Column(name = "countdown_from", insertable = false, updatable = false)
    private Instant countdownFrom;

    @Column(name = "countdown_due_at", insertable = false, updatable = false)
    private Instant countdownDueAt;

    @Column(name = "countdown_attempts", nullable = false, insertable = false, updatable = false)
    private int countdownAttempts;

    @Column(name = "countdown_claimed_until", insertable = false, updatable = false)
    private Instant countdownClaimedUntil;

    @Column(name = "reminded_at", insertable = false, updatable = false)
    private Instant remindedAt;

    @Column(name = "reminder_comment_id", insertable = false, updatable = false)
    private String reminderCommentId;

    @Column(name = "closed_at", insertable = false, updatable = false)
    private Instant closedAt;

    @Column(name = "confidence", precision = 4, scale = 3, insertable = false, updatable = false)
    private BigDecimal confidence;

    @Column(name = "classification", insertable = false, updatable = false)
    private String classification;

    @Column(name = "complex_reason", insertable = false, updatable = false)
    private String complexReason;

    @Column(name = "duplicate_issue_key", insertable = false, updatable = false)
    private String duplicateIssueKey;

    @Column(name = "duplicate_similarity", precision = 4, scale = 3, insertable = false, updatable = false)
    private BigDecimal duplicateSimilarity;

    @Column(name = "best_ticket_id", insertable = false, updatable = false)
    private UUID bestTicketId;

    // Answer and reporter columns (087-tracker-issue-answers), updated via repository.
    @Column(name = "reporter_answer", insertable = false, updatable = false)
    private String reporterAnswer;

    // AC-011.8: the issue has the label tsolve-asked (created from Ask T-Solve).
    @Column(name = "asked_before", nullable = false, updatable = false)
    private boolean askedBefore;

    @Column(name = "reporter_email", insertable = false, updatable = false)
    private String reporterEmail;

    @Column(name = "best_ticket_scope", insertable = false, updatable = false)
    private String bestTicketScope;

    @Column(name = "answered_at", insertable = false, updatable = false)
    private Instant answeredAt;

    @Column(name = "reason_at", insertable = false, updatable = false)
    private Instant reasonAt;

    protected SuggestionResult() {}

    public SuggestionResult(
            UUID projectId, String jiraIssueKey, String issueSummary, String issueDescription, Instant now) {
        this.projectId = projectId;
        this.jiraIssueKey = jiraIssueKey;
        this.issueSummary = issueSummary;
        this.issueDescription = issueDescription;
        this.createdAt = now;
    }

    /** A result for an issue created from Ask T-Solve when {@code askedBefore} is true (AC-011.8). */
    public SuggestionResult(
            UUID projectId,
            String jiraIssueKey,
            String issueSummary,
            String issueDescription,
            Instant now,
            boolean askedBefore) {
        this(projectId, jiraIssueKey, issueSummary, issueDescription, now);
        this.askedBefore = askedBefore;
    }

    public boolean hasSuggestion() {
        return suggestedSolution != null;
    }

    public boolean hasComment() {
        return jiraCommentId != null;
    }

    public String getSuggestedSolution() {
        return suggestedSolution;
    }

    public String getJiraCommentId() {
        return jiraCommentId;
    }

    public Instant getCommentedAt() {
        return commentedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getJiraIssueKey() {
        return jiraIssueKey;
    }

    public String getIssueSummary() {
        return issueSummary;
    }

    public String getIssueDescription() {
        return issueDescription;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public IssueOutcome getOutcome() {
        return outcome;
    }

    public UUID getResolverId() {
        return resolverId;
    }

    public String getDuplicateDecision() {
        return duplicateDecision;
    }

    public String getCountdownState() {
        return countdownState;
    }

    public Instant getCountdownFrom() {
        return countdownFrom;
    }

    public Instant getCountdownDueAt() {
        return countdownDueAt;
    }

    public int getCountdownAttempts() {
        return countdownAttempts;
    }

    public Instant getCountdownClaimedUntil() {
        return countdownClaimedUntil;
    }

    public Instant getRemindedAt() {
        return remindedAt;
    }

    public String getReminderCommentId() {
        return reminderCommentId;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public String getClassification() {
        return classification;
    }

    public String getComplexReason() {
        return complexReason;
    }

    public String getDuplicateIssueKey() {
        return duplicateIssueKey;
    }

    public BigDecimal getDuplicateSimilarity() {
        return duplicateSimilarity;
    }

    public UUID getBestTicketId() {
        return bestTicketId;
    }

    /** {@code YES} (Solved) or {@code NO} (Not solved); null until the Reporter answers (see {@code AnswerKind}). */
    public String getReporterAnswer() {
        return reporterAnswer;
    }

    public boolean isAskedBefore() {
        return askedBefore;
    }

    public String getReporterEmail() {
        return reporterEmail;
    }

    public String getBestTicketScope() {
        return bestTicketScope;
    }

    public Instant getAnsweredAt() {
        return answeredAt;
    }

    public Instant getReasonAt() {
        return reasonAt;
    }
}
