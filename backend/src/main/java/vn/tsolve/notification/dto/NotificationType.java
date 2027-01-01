package vn.tsolve.notification.dto;

/** The catalogue of N2: each type with its sentence (AC-003.4, AC-005.2) and its "Email" flag (AC-005.1). */
public enum NotificationType {
    ISSUE_HANDED_OVER("Issue handed to you", true),
    ISSUE_ACTION_FAILED("Action failed in Jira", true),
    SOLUTION_WAITING_REVIEW("Solution waiting for your review", false),
    REVIEW_DEADLINE_NEAR("Review deadline is near", true),
    SOLUTION_CHANGES_REQUESTED("Changes requested", true),
    SOLUTION_REJECTED("Solution rejected", true),
    SOLUTION_APPROVED("Solution approved", false),
    SOLUTION_NEEDS_UPDATE("Solution needs update", true),
    SOLUTION_UPDATE_ASSIGNED("Solution update assigned to you", true),
    KNOWLEDGE_GAP_ASSIGNED("Knowledge gap assigned to you", false),
    KNOWLEDGE_GAP_REOPENED("Knowledge gap reopened", false),
    PROJECT_HANDED_OVER("Project handed over", false),
    DEFAULT_RESOLVER_CLEARED("Default Resolver cleared", false),
    JIRA_APP_REMOVED("Jira App removed", true);

    private final String sentence;
    private final boolean sendsEmail;

    NotificationType(String sentence, boolean sendsEmail) {
        this.sentence = sentence;
        this.sendsEmail = sendsEmail;
    }

    public String sentence() {
        return sentence;
    }

    public boolean sendsEmail() {
        return sendsEmail;
    }
}
