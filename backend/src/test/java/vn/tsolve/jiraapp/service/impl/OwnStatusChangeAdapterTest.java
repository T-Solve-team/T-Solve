package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload;
import vn.tsolve.jiraapp.service.IssueUpdatedService;
import vn.tsolve.tracker.dto.OwnStatusChange;

class OwnStatusChangeAdapterTest {

    @Test
    void handlesTheMoveAsTheAssigneesOwnMoveInJira_AC_024_12() {
        IssueUpdatedService issueUpdated = mock(IssueUpdatedService.class);

        new OwnStatusChangeAdapter(issueUpdated)
                .statusChanged(new OwnStatusChange("cloud-1", "SUP-7", "VPN", "jira-an", "3", "done"));

        ArgumentCaptor<JiraAppPrincipal> site = ArgumentCaptor.forClass(JiraAppPrincipal.class);
        ArgumentCaptor<IssueUpdatedPayload> sent = ArgumentCaptor.forClass(IssueUpdatedPayload.class);
        verify(issueUpdated).receive(site.capture(), sent.capture());
        assertThat(site.getValue().cloudId()).isEqualTo("cloud-1");
        IssueUpdatedPayload event = sent.getValue();
        assertThat(event.issueKey()).contains("SUP-7");
        assertThat(event.statusCategory()).contains(IssueUpdatedPayload.DONE);
        assertThat(event.statusChange().orElseThrow().from()).isEqualTo("3");
        assertThat(event.draftOwner()).contains("jira-an");
        assertThat(event.summary()).isEqualTo("VPN");
        assertThat(event.description()).isNull();
    }
}
