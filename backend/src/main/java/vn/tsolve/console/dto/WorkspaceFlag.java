package vn.tsolve.console.dto;

import java.util.List;

/** A health flag with why it is set (AC-007.3, AC-007.4, AC-007.11, AC-007.12). */
public record WorkspaceFlag(Kind kind, List<Reason> reasons) {

    /** In the order of the default sort (AC-007.5). */
    public enum Kind {
        FAILING,
        HEAVY,
        UNKNOWN,
        JIRA_NOT_CONNECTED
    }

    public enum Code {
        ERROR_RATE,
        JOB_FAILED,
        SYNC_FAILED,
        SYNC_STALE,
        REQUESTS_PER_MINUTE,
        JOBS_WAITING,
        LOAD_UNAVAILABLE,
        FIGURES_MISSING,
        JIRA_NOT_CONNECTED
    }

    public record Reason(Code code, double value, double limit) {}
}
