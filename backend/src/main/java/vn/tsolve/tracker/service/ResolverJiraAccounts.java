package vn.tsolve.tracker.service;

import java.util.Optional;
import java.util.UUID;

public interface ResolverJiraAccounts {

    /** The Jira account id linked to a T-Solve Account, or empty when unlinked (OD4). */
    Optional<String> jiraAccountId(UUID accountId);
}
