package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;

/**
 * Runs the CLOSE_DUE step (AC-018.2, AC-018.8). No-op collaborator until Task 35 implements the Done transition,
 * CLOSED_NO_RESPONSE recording, {@code IssueClosedEvent} publication and failure hand-over.
 */
@Component
class CountdownCloseStep {

    void run(SuggestionResult row, TrackerIssueState state, JiraAccount account, Instant now) {
        // No-op until Task 35.
    }
}
