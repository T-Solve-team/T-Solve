package vn.tsolve.analytics.service.port;

import java.time.Instant;
import java.util.List;

@FunctionalInterface
public interface TrackerIssueHistory {
    List<Issue> issues(String projectKey, Instant since);

    record Issue(
            String issueKey,
            Instant createdAt,
            Instant resolvedAt,
            String statusCategory,
            Instant statusCategoryChangedAt,
            String reporterAccountId) {}
}
