package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.service.JiraAccountLinkLookup;

class ResolverJiraAccountsAdapterTest {

    private static final UUID RESOLVER = new UUID(544, 21);

    private final JiraAccountLinkLookup links = mock(JiraAccountLinkLookup.class);
    private final ResolverJiraAccountsAdapter adapter = new ResolverJiraAccountsAdapter(links);

    @Test
    void answersTheLinkedJiraAccountOrNothing_AC_021_1_AC_021_3() {
        given(links.trackerAccountId(RESOLVER)).willReturn(Optional.of("jira-1"), Optional.empty());

        assertThat(adapter.jiraAccountId(RESOLVER)).contains("jira-1");
        assertThat(adapter.jiraAccountId(RESOLVER)).isEmpty();
    }
}
