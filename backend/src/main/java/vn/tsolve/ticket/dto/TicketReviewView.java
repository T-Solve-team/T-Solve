package vn.tsolve.ticket.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;

public final class TicketReviewView {

    private TicketReviewView() {}

    public record Project(UUID projectId, String name) {}

    public record Department(UUID id, String name) {}

    public record DepartmentRef(UUID departmentId, String name) {}

    public record ProjectAccess(Project project, UUID departmentId, boolean managed) {}

    public record QueueRow(
            UUID ticketId,
            String sourceTicketId,
            UUID projectId,
            TicketSource source,
            String title,
            String authorName,
            Instant enteredQueueAt,
            LocalDate reviewDueDate,
            SolutionScope solutionScope,
            int version,
            UUID replacesTicketId,
            Integer replacesVersion) {}

    public record QueueItem(
            UUID ticketId,
            String sourceTicketId,
            String title,
            Project project,
            String source,
            String authorName,
            Instant enteredQueueAt,
            OffsetDateTime reviewDueDate,
            String solutionScope,
            int version,
            UUID replacesTicketId,
            Integer replacesVersion) {}

    public record ExpiredRow(
            UUID ticketId,
            String sourceTicketId,
            UUID projectId,
            TicketSource source,
            String title,
            String authorName,
            Instant enteredQueueAt,
            LocalDate reviewDueDate,
            Instant updatedAt,
            Instant expiredAt,
            TicketStatus statusBeforeExpiry) {}

    public record ExpiredItem(
            UUID ticketId,
            String sourceTicketId,
            String title,
            Project project,
            String source,
            String authorName,
            Instant enteredQueueAt,
            OffsetDateTime reviewDueDate,
            OffsetDateTime expiredAt,
            String previousStatus) {}

    public record Solution(
            String symptoms, String rootCause, String resolutionSteps, String workaround, String scope) {}

    public record Evidence(UUID id, String filename, long sizeBytes, String url) {}

    public record Report(String reporter, Instant reportedAt, String reason) {}

    public record VersionSummary(UUID ticketId, int version, String status, String writer, Instant createdAt) {}

    /** The ticket text AI check reads (STORY-015): no identity, no Evidence. */
    public record ReviewText(String title, String description, Solution solution) {}

    public record Feedback(UUID reviewerId, String comment) {}

    /**
     * What any member learns from the status of the issue's ticket (AC-009.13): `NEEDS_UPDATE` with the decision's
     * text, `NEW_VERSION_OPEN`, or `UNPUBLISHED` with the Unpublish actor and its text (null when none).
     */
    public record StatusFeedback(String code, UUID actorId, String text) {}

    /** Review History query parameters as received; the service validates them (STORY-011). */
    public record HistoryFilter(
            UUID departmentId,
            String decision,
            String dateFrom,
            String dateTo,
            int page,
            int size,
            List<String> sort) {}

    public record HistoryItem(
            UUID decisionId,
            UUID ticketId,
            String sourceTicketId,
            String title,
            Project project,
            String decision,
            UUID actorId,
            String actorName,
            String authorName,
            Instant timestamp,
            String reason,
            String comment) {}

    public record NeedsUpdateItem(
            UUID ticketId,
            String sourceTicketId,
            int version,
            String title,
            Project project,
            DepartmentRef department,
            String writerName,
            Instant enteredNeedsUpdateAt,
            long reportCount,
            Double helpfulRate,
            long ratingCount,
            int wrongMarkCount,
            UUID assigneeId,
            String assigneeName,
            String openVersionStatus) {}

    public record NeedsUpdateAssignee(UUID id, String fullName, String email) {}

    public record Detail(
            UUID ticketId,
            String sourceTicketId,
            String title,
            String description,
            Project project,
            Department department,
            LocalDate resolvedDate,
            String sourceLink,
            String source,
            String status,
            String solutionScope,
            UUID updateAssigneeId,
            UUID authorId,
            String authorName,
            OffsetDateTime reviewDueDate,
            Solution solution,
            List<Evidence> evidence,
            String lastReviewComment,
            String lastReviewerName,
            boolean canDecide,
            List<Report> reports,
            int version,
            UUID replacesTicketId,
            UUID replacedByTicketId,
            List<VersionSummary> versions,
            long useCount) {}
}
