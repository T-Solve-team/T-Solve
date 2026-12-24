package vn.tsolve.triage.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.tsolve.tracker.dto.IssueOutcome;

/**
 * Read-only view of the tracker's {@code suggestion_result} for the history and Issue Assist; triage never writes the table, so the
 * tracker's own entity and changeset stay its own. {@code sources_used} is kept as raw JSON: an item the writer got
 * wrong must not fail the whole row (AC-004.4).
 */
@Entity
@Immutable
@Table(name = "suggestion_result")
public class SuggestionResultRecord {

    @Id
    @Column(name = "suggestion_id")
    private UUID id;

    @Column(name = "project_id", nullable = false)
    // The Project's public_id (tracker's 019-tracker-suggestion-uuid-keys).
    private UUID projectId;

    @Column(name = "jira_issue_key", nullable = false)
    private String jiraIssueKey;

    @Column(name = "issue_summary", columnDefinition = "text")
    private String issueSummary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sources_used", nullable = false, columnDefinition = "jsonb")
    private String sourcesUsed;

    @Column(name = "suggested_solution", columnDefinition = "text")
    private String suggestedSolution;

    @Column(name = "reporter_answer")
    private String reporterAnswer;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "classification")
    private String classification;

    @Column(name = "complex_reason")
    private String complexReason;

    @Column(name = "confidence")
    private BigDecimal confidence;

    @Column(name = "duplicate_issue_key")
    private String duplicateIssueKey;

    @Column(name = "duplicate_similarity")
    private BigDecimal duplicateSimilarity;

    @Column(name = "duplicate_decision")
    private String duplicateDecision;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome")
    private IssueOutcome outcome;

    @Column(name = "resolver_id")
    private UUID resolverId;

    // Written by the tracker; read for the Jira App's issue panel (AC-012.1).
    @Column(name = "best_ticket_id", insertable = false, updatable = false)
    private UUID bestTicketId;

    @Column(name = "jira_comment_id", insertable = false, updatable = false)
    private String jiraCommentId;

    @Column(name = "asked_before", nullable = false, insertable = false, updatable = false)
    private boolean askedBefore;

    protected SuggestionResultRecord() {}

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getJiraIssueKey() {
        return jiraIssueKey;
    }

    public String getSourcesUsed() {
        return sourcesUsed;
    }

    public String getSuggestedSolution() {
        return suggestedSolution;
    }

    public String getReporterAnswer() {
        return reporterAnswer;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getClassification() {
        return classification;
    }

    public String getComplexReason() {
        return complexReason;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public String getDuplicateIssueKey() {
        return duplicateIssueKey;
    }

    public BigDecimal getDuplicateSimilarity() {
        return duplicateSimilarity;
    }

    /** The Jira title as the tracker stored it when the issue arrived; null for an issue recorded without one. */
    public String getIssueSummary() {
        return issueSummary;
    }

    public String getDuplicateDecision() {
        return duplicateDecision;
    }

    public IssueOutcome getOutcome() {
        return outcome;
    }

    public UUID getResolverId() {
        return resolverId;
    }

    public UUID getBestTicketId() {
        return bestTicketId;
    }

    public String getJiraCommentId() {
        return jiraCommentId;
    }

    public boolean isAskedBefore() {
        return askedBefore;
    }
}
