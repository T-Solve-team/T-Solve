package vn.tsolve.jiraapp.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.common.security.JiraAppPrincipal;

/** The Ask T-Solve conversation behind an issue (jira-app AC-010.20, AC-010.21, AC-015.16 to AC-015.18). */
public interface JiraAppAskLogService {

    /** Links the conversation to each issue that is in the FIT's project and reported by the caller. */
    void linkIssues(JiraAppPrincipal caller, UUID conversationId, List<String> issueIds);

    /** The issue's conversation log for a member of its Project; 404 MSG04 without one. */
    List<AskLogEntry> logOf(JiraAppPrincipal caller, String issueKey);
}
