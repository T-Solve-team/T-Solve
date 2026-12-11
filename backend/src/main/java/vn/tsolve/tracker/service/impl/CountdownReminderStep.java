package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;

/**
 * Runs the REMINDER_DUE step (AC-018.1, AC-018.7, TR2, TR9). No-op collaborator until Task 34 implements reminder
 * posting, {@code tsolve.assist} property updates and advancing the row to CLOSE_DUE.
 */
@Component
class CountdownReminderStep {

    void run(
            SuggestionResult row,
            TrackerIssueState state,
            JiraAccount account,
            AutoClose autoClose,
            WorkingHours workingHours,
            Instant now) {
        // No-op until Task 34.
    }
}
