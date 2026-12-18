package vn.tsolve.tracker.service;

import java.util.List;
import java.util.Optional;
import vn.tsolve.tracker.dto.IssueOutcomeView;
import vn.tsolve.tracker.dto.IssueTimelineEntry;

public interface IssueOutcomes {

    /** The current Issue Assist outcome and Resolver of an issue, or empty for an unknown issue key (AC-021.6). */
    Optional<IssueOutcomeView> of(String issueKey);

    /**
     * The issue's timeline oldest first (newest last), ordered by {@code (occurred_at, id)}; empty for an unknown
     * issue key (AC-021.6).
     */
    List<IssueTimelineEntry> timeline(String issueKey);
}
