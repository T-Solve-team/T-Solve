package vn.tsolve.triage.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record IssueAssistDetail(
        @JsonUnwrapped IssueAssistSummary summary,
        String suggestedSolution,
        List<Source> sources,
        int restrictedSourceCount,
        Duplicate possibleDuplicate,
        List<WrongMark> wrongMarks,
        List<TimelineEntry> timeline,
        Permissions actions) {

    public record Source(String type, String id, String title, BigDecimal similarity) {}

    public record Duplicate(String issueKey, BigDecimal similarity, String jiraIssueUrl) {}

    public record WrongMark(String resolverName, String reason, String text, Instant markedAt) {}

    public record TimelineEntry(
            String type,
            Instant at,
            String actorName,
            String reason,
            String previousResolverName,
            String resolverName) {
        public TimelineEntry(String type, Instant at, String actorName, String reason) {
            this(type, at, actorName, reason, null, null);
        }
    }

    public record Permissions(boolean canMarkWrong, boolean canDecideDuplicate) {}
}
