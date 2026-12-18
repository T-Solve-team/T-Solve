package vn.tsolve.chatbot.answer.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;

/** Ties Ask T-Solve conversations to the issues created from them (jira-app AC-010.20, AC-010.21, AC-015.16). */
public interface AskConversationLinks {

    /** Whether the conversation has Ask T-Solve answers asked in this Project. */
    boolean hasAnswers(UUID conversationId, UUID projectId);

    /** Links the conversation to the issue; linking it again changes nothing. */
    void link(UUID conversationId, String issueKey);

    /** Whether any conversation is linked to the issue. */
    boolean hasLog(String issueKey);

    /** The questions and answers linked to the issue, oldest first; empty when none. */
    List<AskLogEntry> logOf(String issueKey);
}
