package vn.tsolve.triage.dto;

import java.math.BigDecimal;
import java.time.Instant;
import vn.tsolve.tracker.dto.IssueOutcome;

public record IssueAssistSummary(
        String issueKey,
        String issueSummary,
        String jiraIssueUrl,
        SuggestionProject project,
        Instant createdAt,
        String classification,
        String complexReason,
        BigDecimal confidence,
        String possibleDuplicateKey,
        IssueOutcome outcome,
        String resolverName) {}
