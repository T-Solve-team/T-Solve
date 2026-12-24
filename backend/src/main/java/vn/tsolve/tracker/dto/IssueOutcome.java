package vn.tsolve.tracker.dto;

public enum IssueOutcome {
    WAITING_FOR_REPORTER,
    SOLVED_AUTOMATICALLY,
    CLOSED_NO_RESPONSE,
    HANDED_TO_PERSON,
    REOPENED,
    NO_SUGGESTION,
    /** IssueClosedEvent value only: never stored (ck_suggestion_outcome rejects it) or offered by the API. */
    CLOSED_IN_JIRA
}
