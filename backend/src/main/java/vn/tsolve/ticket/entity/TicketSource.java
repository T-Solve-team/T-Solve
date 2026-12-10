package vn.tsolve.ticket.entity;

public enum TicketSource {
    SOLUTION_FORM,
    JIRA_IMPORT,
    CSV,
    MANUAL,
    UPDATE;

    /** Sources that enter the Review Queue and follow every review rule (STORY-016, D-R1). */
    public boolean isReviewed() {
        return this == SOLUTION_FORM || this == UPDATE;
    }
}
