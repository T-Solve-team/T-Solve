package vn.tsolve.knowledgegap.event;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Published inside the transaction that assigns or hands over a Knowledge gap to a new assignee (STORY-004 AC-004.2,
 * STORY-008 AC-008.2). Listen with {@code @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)}.
 */
public record KnowledgeGapAssignedEvent(
        UUID gapId, UUID assigneeId, String title, String departmentName, LocalDate dueDate, String eventKey) {

    @Override
    public String toString() {
        return "KnowledgeGapAssignedEvent[gapId=" + gapId + ", assigneeId=" + assigneeId + ", eventKey=" + eventKey
                + "]";
    }
}
