package vn.tsolve.tracker.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The Jira issues assigned to the caller (STORY-024).
 *
 * @param linked false when no Jira account is linked to the caller (AC-024.3)
 * @param nextPageToken null on the last page (AC-024.2)
 */
public record MyTicketsResponse(boolean linked, String nextPageToken, List<MyTicket> issues) {

    /** {@code url} opens the issue in Jira; {@code priority} is null when the Jira project has none. */
    public record MyTicket(
            String key,
            String url,
            String summary,
            UUID projectId,
            String projectName,
            String priority,
            MyTicketStatus status,
            Instant updatedAt,
            boolean hasOpenDraft) {}
}
