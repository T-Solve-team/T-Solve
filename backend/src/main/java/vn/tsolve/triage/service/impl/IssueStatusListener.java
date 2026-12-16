package vn.tsolve.triage.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.event.IssueReopenedEvent;
import vn.tsolve.triage.repository.IssueEmbeddingRepository;

@Component
public class IssueStatusListener {
    private static final Logger log = LoggerFactory.getLogger(IssueStatusListener.class);
    private final IssueEmbeddingRepository issues;

    public IssueStatusListener(IssueEmbeddingRepository issues) {
        this.issues = issues;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onClosed(IssueClosedEvent event) {
        setOpen(event.issueKey(), false);
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onReopened(IssueReopenedEvent event) {
        setOpen(event.issueKey(), true);
    }

    private void setOpen(String issueKey, boolean open) {
        try {
            issues.setOpen(issueKey, open);
        } catch (RuntimeException failure) {
            log.warn(
                    "Issue status update failed for {}: {}",
                    issueKey,
                    failure.getClass().getSimpleName());
        }
    }
}
