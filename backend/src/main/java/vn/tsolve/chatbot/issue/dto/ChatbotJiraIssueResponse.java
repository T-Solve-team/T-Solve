package vn.tsolve.chatbot.issue.dto;

public record ChatbotJiraIssueResponse(String issueKey, String issueUrl) {
    public static ChatbotJiraIssueResponse fromSite(String siteUrl, String issueKey) {
        return new ChatbotJiraIssueResponse(issueKey, siteUrl.replaceAll("/+$", "") + "/browse/" + issueKey);
    }
}
