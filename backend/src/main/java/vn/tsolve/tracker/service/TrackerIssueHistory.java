package vn.tsolve.tracker.service;

import java.time.Instant;
import java.util.List;
import vn.tsolve.tracker.dto.TrackerIssueRecord;

/** The issues of a Jira project for the dashboard's read model (STORY-022). */
public interface TrackerIssueHistory {

    /**
     * The issues created or resolved at or after {@code since}, read from Jira as the bound Workspace's Jira App and
     * never stored. An issue whose status category changed since then is included, because that is its resolved time
     * when Jira has no resolution date, and the sign that it was reopened (dashboard-audit AC-007.4).
     *
     * @throws vn.tsolve.tracker.exception.TrackerUnavailableException when any page cannot be read (AC-022.3)
     */
    List<TrackerIssueRecord> issues(String projectKey, Instant since);
}
