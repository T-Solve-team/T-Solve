package vn.tsolve.tracker.service.impl;

/** Maps Issue Assist reason codes to fixed English sentences; never echoes unknown inputs or Jira response bodies. */
final class IssueAssistReasons {

    static final String NO_DEFAULT_RESOLVER_TEXT = "No Resolver is assigned yet: assign it in Jira";
    static final String FALLBACK_TEXT = "The action could not be completed in Jira.";

    private IssueAssistReasons() {}

    static String text(String reasonCode) {
        if (reasonCode == null || reasonCode.isBlank()) {
            return FALLBACK_TEXT;
        }
        return switch (reasonCode) {
            case "NO_DONE_TRANSITION" -> "Closing for no response failed: the workflow has no transition to Done.";
            case "CLOSE_UNAVAILABLE" -> "Closing for no response failed: Jira was unavailable after retries.";
            case "CLOSE_REFUSED" -> "Closing for no response failed: Jira refused the transition.";
            case "JIRA_NOT_CONNECTED" -> "Action failed: the workspace has no connected Jira account.";
            case "JIRA_READ_REFUSED" -> "Action failed: Jira refused to read the issue.";
            case "RESOLVER_NOT_LINKED" ->
                "Could not assign the issue in Jira: the selected Resolver has no linked Jira account.";
            case "ASSIGNEE_REFUSED" -> "Could not assign the issue in Jira: Jira refused the assignee change.";
            case "NO_DEFAULT_RESOLVER" -> NO_DEFAULT_RESOLVER_TEXT;
            case "NO_RESOLVER" -> "Hand-over failed: the project has no Resolver assigned.";
            case "ASSIGNEE_NOT_IN_TSOLVE" -> "The current Jira assignee is not linked to a T-Solve account.";
            case "DUPLICATE_LINK_TYPE_MISSING" ->
                "Linking the duplicate failed: the Duplicate link type does not exist on the Jira site.";
            case "JIRA_REFUSED" -> "Action failed: Jira refused the request.";
            case "JIRA_UNAVAILABLE" -> "Action failed: Jira was temporarily unavailable.";
            case "ISSUE_NOT_OPEN" -> "Countdown stopped: the issue is no longer open in Jira.";
            case "REPORTER_COMMENTED" -> "Countdown stopped: the reporter commented on the issue.";
            case "RESOLVER_ASSIGNED" -> "Countdown stopped: a Resolver was assigned to the issue.";
            case "RESOLVER_COMMENTED" -> "Countdown stopped: a Resolver commented on the issue.";
            case "PRIORITY_URGENT" -> "Countdown stopped: the issue priority is High or Highest.";
            default -> statusSuffixedText(reasonCode);
        };
    }

    private static String statusSuffixedText(String reasonCode) {
        if (reasonCode.startsWith("CLOSE_REFUSED_")) {
            String status = httpStatusSuffix(reasonCode, "CLOSE_REFUSED_");
            return status != null
                    ? "Closing for no response failed: Jira refused the transition (HTTP " + status + ")."
                    : "Closing for no response failed: Jira refused the transition.";
        }
        if (reasonCode.startsWith("JIRA_REFUSED_")) {
            String status = httpStatusSuffix(reasonCode, "JIRA_REFUSED_");
            return status != null
                    ? "Action failed: Jira refused the request (HTTP " + status + ")."
                    : "Action failed: Jira refused the request.";
        }
        if (reasonCode.startsWith("ASSIGNEE_REFUSED_")) {
            String status = httpStatusSuffix(reasonCode, "ASSIGNEE_REFUSED_");
            return status != null
                    ? "Could not assign the issue in Jira: Jira refused the assignee change (HTTP " + status + ")."
                    : "Could not assign the issue in Jira: Jira refused the assignee change.";
        }
        return FALLBACK_TEXT;
    }

    private static String httpStatusSuffix(String reasonCode, String prefix) {
        String suffix = reasonCode.substring(prefix.length());
        if (suffix.length() != 3) {
            return null;
        }
        for (int i = 0; i < suffix.length(); i++) {
            if (!Character.isDigit(suffix.charAt(i))) {
                return null;
            }
        }
        return suffix;
    }
}
