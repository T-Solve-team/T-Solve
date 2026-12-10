package vn.tsolve.knowledgegap.service.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.service.GapSignalService;
import vn.tsolve.triage.event.TriageKnowledgeGapEvent;

/** Records a committed triage gap event for an Issue without a suggestion as a signal (AC-001.2, AC-001.8). */
@Component
public class TriageGapListener {

    private final GapSignalService signalService;

    public TriageGapListener(GapSignalService signalService) {
        this.signalService = signalService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(TriageKnowledgeGapEvent event) {
        if (event == null) {
            return;
        }
        signalService.record(new GapSignalInput(
                GapSignalKind.ISSUE,
                event.issueKey(),
                event.departmentIds(),
                event.projectId(),
                event.summary(),
                event.issueVector(),
                event.occurredAt()));
    }
}
