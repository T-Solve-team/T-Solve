package vn.tsolve.tracker.dto;

import java.util.UUID;

/** The Resolver auto-assign chose for an Issue, and why (STORY-023, AC-023.15). */
public record Recommendation(UUID resolverId, String jiraAccountId, Way way, Urgency urgency) {

    public enum Way {
        SIMILAR_TICKETS,
        LEAST_WORK
    }

    /** The reason of the AUTO_ASSIGNED event, for example {@code SIMILAR_TICKETS:5:SLA}; the web app reads the way. */
    public String reason() {
        return way + ":" + urgency.level() + ":" + urgency.source();
    }
}
