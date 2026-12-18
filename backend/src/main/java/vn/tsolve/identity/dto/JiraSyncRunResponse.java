package vn.tsolve.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record JiraSyncRunResponse(
        Status status,
        Instant startedAt,
        Instant finishedAt,
        int created,
        int updated,
        int deactivated,
        int reactivated,
        List<Skipped> skipped,
        List<String> warnings) {

    public enum Status {
        RUNNING,
        SUCCEEDED,
        FAILED
    }

    public record Skipped(String jiraDisplayName, SkipReason reason) {}
}
