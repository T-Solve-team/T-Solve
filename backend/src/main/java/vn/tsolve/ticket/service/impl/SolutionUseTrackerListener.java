package vn.tsolve.ticket.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.event.IssueClosedEvent;

/**
 * Records an automatic Solution use (no Account) when the tracker closes an Issue as solved automatically (AC-014.3,
 * design U4). Runs after the closing transaction commits so the bound Workspace stays active for the new transaction.
 */
@Component
public class SolutionUseTrackerListener {

    private static final Logger log = LoggerFactory.getLogger(SolutionUseTrackerListener.class);

    private final SolutionUseServiceImpl uses;

    public SolutionUseTrackerListener(SolutionUseServiceImpl uses) {
        this.uses = uses;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void on(IssueClosedEvent event) {
        if (event == null || event.outcome() != IssueOutcome.SOLVED_AUTOMATICALLY || event.bestTicketId() == null) {
            return;
        }
        String issueKey = event.issueKey();
        if (issueKey == null || issueKey.isBlank()) {
            return;
        }
        try {
            uses.recordAutomaticUse(issueKey, event.bestTicketId());
        } catch (RuntimeException failure) {
            String errorType = failure.getClass().getSimpleName();
            log.warn("Automatic solution use failed for {}: {}", issueKey, errorType);
        }
    }
}
