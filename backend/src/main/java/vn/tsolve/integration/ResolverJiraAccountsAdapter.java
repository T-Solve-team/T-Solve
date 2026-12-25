package vn.tsolve.integration;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

/**
 * Bridges the tracker's {@link ResolverJiraAccounts} port (AC-021.1, AC-021.3, AC-023.3; OD4) to identity's stored
 * Jira account links (identity AC-001.83).
 */
@Component
public class ResolverJiraAccountsAdapter implements ResolverJiraAccounts {

    private final JiraAccountLinkLookup links;

    public ResolverJiraAccountsAdapter(JiraAccountLinkLookup links) {
        this.links = links;
    }

    @Override
    public Optional<String> jiraAccountId(UUID accountId) {
        return links.trackerAccountId(accountId);
    }
}
