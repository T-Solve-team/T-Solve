package vn.tsolve.chatbot.answer.dto;

import java.time.Instant;
import java.util.List;

/** One question and answer of an Ask T-Solve conversation linked to an issue (jira-app AC-015.16). */
public record AskLogEntry(
        String question, Instant askedAt, String outcome, String answerText, List<ChatbotCitation> citations) {}
