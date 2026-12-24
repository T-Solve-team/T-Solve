package vn.tsolve.triage.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * What the Jira App's issue panel reads of an Issue Assist result for one user (AC-012.1; jira-app STORY-015).
 * {@code commentedAt} and {@code commentId} are null when the Automatic comment was not posted; {@code bestTicketId}
 * is null when there is none or the user may not open it. {@code askedFirst} records whether the reporter
 * already asked T-Solve, even when Assist was off. {@code duplicateIssueKey} is null when there is no open Possible
 * duplicate left to decide.
 */
public record PanelDetail(
        Instant commentedAt,
        String commentId,
        BigDecimal confidence,
        UUID bestTicketId,
        boolean askedFirst,
        String duplicateIssueKey,
        boolean canDecideDuplicate) {}
