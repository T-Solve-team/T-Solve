package vn.tsolve.chatbot.answer.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Knowledge gap signal published inside the transaction that stores a {@code NO_SOURCE} Chatbot answer (chatbot
 * STORY-018, AC-018.1–018.6). Listen with {@code @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)}.
 * {@code departmentIds} is always empty: a question has no Department (AC-018.3).
 */
public record ChatbotKnowledgeGapEvent(
        UUID answerId,
        String question,
        float[] queryVector,
        List<UUID> departmentIds,
        UUID projectId,
        Source source,
        Instant occurredAt) {

    public enum Source {
        WEB,
        JIRA_APP
    }

    @Override
    public String toString() {
        return "ChatbotKnowledgeGapEvent[answerId=" + answerId + ", source=" + source + "]";
    }
}
