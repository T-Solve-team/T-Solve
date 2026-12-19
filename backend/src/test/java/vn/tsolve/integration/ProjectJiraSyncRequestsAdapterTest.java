package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.service.JiraSync;

class ProjectJiraSyncRequestsAdapterTest {

    private final JiraSync jiraSync = mock(JiraSync.class);
    private final ProjectJiraSyncRequestsAdapter adapter = new ProjectJiraSyncRequestsAdapter(jiraSync);

    @Test
    void queuesARunThroughIdentity_AC_014_4() {
        given(jiraSync.requestRun()).willReturn(UUID.randomUUID());

        adapter.requestRun();

        verify(jiraSync).requestRun();
    }

    @Test
    void letsAFailurePropagateForTheCallerToLog_AC_014_5() {
        given(jiraSync.requestRun()).willThrow(new IllegalStateException("queue down"));

        assertThatThrownBy(adapter::requestRun).isInstanceOf(IllegalStateException.class);
    }
}
