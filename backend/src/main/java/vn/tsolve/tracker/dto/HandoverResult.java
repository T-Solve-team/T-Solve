package vn.tsolve.tracker.dto;

import java.util.UUID;

/** Outcome of handing an Issue to a Resolver (STORY-021: AC-021.1, AC-021.2, AC-021.5). */
public record HandoverResult(Status status, UUID resolverId, String reason) {

    public enum Status {
        KEPT_ASSIGNEE,
        ASSIGNED_DEFAULT,
        AUTO_ASSIGNED,
        UNASSIGNED,
        ACTION_FAILED
    }
}
