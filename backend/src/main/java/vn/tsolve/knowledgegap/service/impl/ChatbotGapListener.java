package vn.tsolve.knowledgegap.service.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.service.GapSignalService;

/** Records a committed Chatbot {@code NO_SOURCE} answer as a Knowledge gap signal (AC-001.1, AC-001.8). */
@Component
public class ChatbotGapListener {

    private final GapSignalService signalService;

    public ChatbotGapListener(GapSignalService signalService) {
        this.signalService = signalService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(ChatbotKnowledgeGapEvent event) {
        if (event == null) {
            return;
        }
        signalService.record(new GapSignalInput(
                kindOf(event.source()),
                event.answerId() == null ? null : event.answerId().toString(),
                event.departmentIds(),
                event.projectId(),
                event.question(),
                event.queryVector(),
                event.occurredAt()));
    }

    private static GapSignalKind kindOf(ChatbotKnowledgeGapEvent.Source source) {
        if (source == null) {
            return null;
        }
        return switch (source) {
            case WEB -> GapSignalKind.CHATBOT_WEB;
            case JIRA_APP -> GapSignalKind.CHATBOT_JIRA_APP;
        };
    }
}
