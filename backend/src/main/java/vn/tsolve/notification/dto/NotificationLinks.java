package vn.tsolve.notification.dto;

/**
 * The path on the Workspace site where a notification leads, per the spec table "Targets and links"; null for an Issue
 * stored without an issue key (AC-005.11).
 */
public final class NotificationLinks {

    private NotificationLinks() {}

    public static String path(NotificationType type, NotificationTarget target) {
        return switch (target.targetType()) {
            case ISSUE -> target.key() == null || target.key().isBlank() ? null : "/issue-assist/" + target.targetId();
            case SOLUTION -> "/tickets/" + target.targetId();
            case KNOWLEDGE_GAP -> "/knowledge-gaps/" + target.targetId();
            case PROJECT ->
                switch (type) {
                    case PROJECT_HANDED_OVER -> "/review-queue";
                    default -> "/jira-integration/projects/" + target.targetId();
                };
            case WORKSPACE -> "/workspace-settings?tracker=jira";
        };
    }
}
