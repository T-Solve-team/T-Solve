package vn.tsolve.console.dto;

import java.util.List;

/** A "Failing" or "Heavy" flag with why it is set (AC-007.3, AC-007.4). */
public record WorkspaceFlag(Kind kind, List<Reason> reasons) {

    public enum Kind {
        FAILING,
        HEAVY
    }

    public enum Code {
        ERROR_RATE,
        JOB_FAILED,
        SYNC_FAILED,
        SYNC_STALE,
        REQUESTS_PER_MINUTE,
        JOBS_WAITING
    }

    public record Reason(Code code, double value, double limit) {}
}
