package vn.tsolve.knowledgegap.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Published inside the transaction that reopens a closed Knowledge gap with an Active assignee (STORY-006 AC-006.2).
 * Listen with {@code @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)}.
 */
public record KnowledgeGapReopenedEvent(
        UUID gapId, UUID assigneeId, String title, String departmentName, int newSignals, Instant reopenedAt) {

    @Override
    public String toString() {
        return "KnowledgeGapReopenedEvent[gapId=" + gapId + ", assigneeId=" + assigneeId + ", newSignals=" + newSignals
                + ", reopenedAt=" + reopenedAt + "]";
    }
}
