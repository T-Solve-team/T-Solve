package vn.tsolve.analytics.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record KnowledgeDashboardResponse(
        Period period,
        Options options,
        Outcomes outcomes,
        Coverage coverage,
        Feedback feedback,
        KnowledgeGaps knowledgeGaps,
        IssueAssist issueAssist,
        Chatbot chatbot,
        Freshness freshness) {
    public record Period(LocalDate from, LocalDate to) {}

    public record Options(List<DepartmentOption> departments, List<ProjectOption> projects) {}

    public record DepartmentOption(UUID departmentId, String name) {}

    public record ProjectOption(UUID projectId, String name, UUID departmentId) {}

    public record Outcomes(
            long approved,
            long rejected,
            long changesRequested,
            Double approvalRate,
            long pendingReview,
            long expired,
            long needsUpdate,
            List<DayOutcome> perDay,
            List<ProjectOutcome> perProject) {}

    public record DayOutcome(LocalDate date, long approved, long rejected, long changesRequested) {}

    public record ProjectOutcome(UUID projectId, String name, long approved, long rejected, long changesRequested) {}

    public record Coverage(
            long publishedTickets, long allTickets, Double publishedShare, List<DepartmentCoverage> perDepartment) {}

    public record DepartmentCoverage(
            UUID departmentId, String name, long publishedTickets, long allTickets, Double publishedShare) {}

    public record Feedback(
            long helpful,
            long notHelpful,
            Double helpfulRate,
            List<TicketFeedback> topRated,
            List<TicketFeedback> lowestRated) {}

    public record TicketFeedback(UUID ticketId, String title, long helpful, long notHelpful, double helpfulRate) {}

    public record KnowledgeGaps(Long openTopics) {}

    public record Rate(long numerator, long denominator, Double value) {
        public static Rate of(long numerator, long denominator) {
            return new Rate(numerator, denominator, denominator == 0 ? null : (double) numerator / denominator);
        }
    }

    public record IssueAssist(
            long withAutomaticComment,
            Rate solvedAutomatically,
            Rate closedNoResponse,
            Rate handedToPerson,
            Rate waiting,
            Rate accuracy,
            Rate coverage,
            Rate resolverUse,
            List<Threshold> thresholds,
            Double mttrHours,
            long resolvedIssues,
            BaselineStatus baselineStatus,
            Double baselineMttrHours,
            long baselineIssues,
            Double mttrReduction,
            Double hoursSaved,
            List<ProjectRef> projectsWithoutBaseline) {}

    public enum BaselineStatus {
        AVAILABLE,
        NOT_ENOUGH_DATA
    }

    public record Threshold(UUID projectId, String name, double threshold, List<ThresholdChange> changes) {}

    public record ThresholdChange(Instant at, double from, double to) {}

    public record ProjectRef(UUID projectId, String name) {}

    public record Chatbot(Rate deflection, LocalDate countedThrough) {}

    public record Freshness(Instant lastSuccessAt, boolean lastRunFailed) {}
}
