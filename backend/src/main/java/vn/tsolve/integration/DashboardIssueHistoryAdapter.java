package vn.tsolve.integration;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import vn.tsolve.analytics.service.port.TrackerIssueHistory;

/** Bridges the dashboard's issue history port to the tracker (tracker STORY-022, dashboard-audit AC-007.2). */
@Component
public class DashboardIssueHistoryAdapter implements TrackerIssueHistory {

    private final vn.tsolve.tracker.service.TrackerIssueHistory history;

    public DashboardIssueHistoryAdapter(vn.tsolve.tracker.service.TrackerIssueHistory history) {
        this.history = history;
    }

    @Override
    public List<Issue> issues(String projectKey, Instant since) {
        return history.issues(projectKey, since).stream()
                .map(issue -> new Issue(
                        issue.key(),
                        issue.createdAt(),
                        issue.resolvedAt(),
                        issue.statusCategory(),
                        issue.statusCategoryChangedAt(),
                        issue.reporterAccountId()))
                .toList();
    }
}
