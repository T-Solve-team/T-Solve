package vn.tsolve.triage.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Knowledge gap signal published inside the transaction that stores a suggestion result whose Confidence is null or
 * below its Project's threshold (triage STORY-011, AC-011.1–011.3). Listen with
 * {@code @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)}.
 */
public record TriageKnowledgeGapEvent(
        String issueKey,
        UUID projectId,
        List<UUID> departmentIds,
        String summary,
        float[] issueVector,
        Instant occurredAt) {

    @Override
    public String toString() {
        return "TriageKnowledgeGapEvent[issueKey=" + issueKey + "]";
    }
}
