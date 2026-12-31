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
            case "SEVERAL_DONE_TRANSITIONS" ->
                "Closing for no response failed: the workflow has more than one way to Done.";
            case "DONE_NEEDS_FIELD" -> "Closing for no response failed: the change to Done has a required field.";
            case "DONE_MEANS_CANCELLED" -> "Closing for no response failed: the only way to Done means cancelled.";
            case "CLOSE_UNAVAILABLE" -> "Closing for no response failed: Jira was unavailable after retries.";
            case "CLOSE_REFUSED" -> "Closing for no response failed: Jira refused the transition.";
            case "SOLVED_NO_DONE_TRANSITION" ->
                "Closing after the Reporter's Solved failed: the workflow has no transition to Done.";
            case "SOLVED_SEVERAL_DONE_TRANSITIONS" ->
                "Closing after the Reporter's Solved failed: the workflow has more than one way to Done.";
            case "SOLVED_DONE_NEEDS_FIELD" ->
                "Closing after the Reporter's Solved failed: the change to Done has a required field.";
            case "SOLVED_DONE_MEANS_CANCELLED" ->
                "Closing after the Reporter's Solved failed: the only way to Done means cancelled.";
            case "SOLVED_CLOSE_REFUSED" -> "Closing after the Reporter's Solved failed: Jira refused the transition.";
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
            default -> statusSuffixedText(reasonCode);
        };
    }

    /** What the person in charge has to do when T-Solve did not close a solved Issue (AC-017.8, AC-017.9). */
    static String closingNote(String reasonCode) {
        String why =
                switch (reasonCode) {
                    case "SOLVED_NO_DONE_TRANSITION" -> "the workflow has no way to Done from this status.";
                    case "SOLVED_SEVERAL_DONE_TRANSITIONS" -> "the workflow has more than one way to Done.";
                    case "SOLVED_DONE_NEEDS_FIELD" -> "the change to Done has a required field.";
                    case "SOLVED_DONE_MEANS_CANCELLED" -> "the only way to Done means cancelled.";
                    case "SOLVED_CLOSE_REFUSED" -> "Jira refused the change.";
                    default -> "T-Solve is not connected to Jira.";
                };
        return "The reporter confirmed that this issue is solved. Please close it in Jira. T-Solve did not close it: "
                + why;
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
