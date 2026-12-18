package vn.tsolve.tracker.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.TimelineEvent;

public interface IssueAssistRecorder {

    /**
     * Records outcome/resolver updates and timeline events for one issue in a single transaction. {@code outcome} or
     * {@code resolverId} may be {@code null} to keep the current stored value.
     */
    void record(String issueKey, IssueOutcome outcome, UUID resolverId, List<TimelineEvent> events);
}
