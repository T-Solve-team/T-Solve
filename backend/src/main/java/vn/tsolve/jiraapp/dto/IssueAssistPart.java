package vn.tsolve.jiraapp.dto;

/** What the panel shows a member about what T-Solve's AI told the Reporter (jira-app STORY-015). */
public record IssueAssistPart(
        boolean unavailable,
        String detailUrl,
        AiReply reply,
        boolean askedFirst,
        boolean hasAskLog,
        PossibleDuplicate duplicate) {

    /** Reading the Issue Assist result failed: MSG06 in place of the part (AC-015.13). */
    public static IssueAssistPart failed() {
        return new IssueAssistPart(true, null, null, false, false, null);
    }
}
