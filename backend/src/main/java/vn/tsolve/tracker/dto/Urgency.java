package vn.tsolve.tracker.dto;

/** How urgent an Issue is, from 1 to 5, and which Jira field gave that level (AC-023.10). */
public record Urgency(int level, Source source) {

    /** On equal levels the first one is named. */
    public enum Source {
        SLA,
        DUE_DATE,
        PRIORITY,
        NONE
    }
}
