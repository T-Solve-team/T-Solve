package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerProjectPage;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.service.JiraServiceAccount;

/** STORY-015: the projects the Workspace's Jira App can see, for the Project module. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class TrackerProjectListTest {

    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final TrackerProjectRef HR = new TrackerProjectRef("HR", "People", "42", "Staff");
    private static final TrackerProjectRef IT = new TrackerProjectRef("ITSUP", "IT support", null, null);

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    private TrackerProjectServiceImpl service() {
        return new TrackerProjectServiceImpl(serviceAccount, jira);
    }

    @Test
    void readsEveryPageInOrderUntilTheLast_AC_015_1() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.searchProjects(ACCOUNT, 0)).willReturn(new TrackerProjectPage(List.of(HR), false));
        given(jira.searchProjects(ACCOUNT, 1)).willReturn(new TrackerProjectPage(List.of(IT), true));

        TrackerProjectList list = service().listProjects();

        assertThat(list.outcome()).isEqualTo(Outcome.FOUND);
        assertThat(list.projects()).containsExactly(HR, IT);

        // A page that is not the last but is empty ends the read: no endless loop on a misbehaving Jira.
        given(jira.searchProjects(ACCOUNT, 0)).willReturn(new TrackerProjectPage(List.of(), false));
        assertThat(service().listProjects().projects()).isEmpty();
        verify(jira, never()).searchProjects(ACCOUNT, 2);
    }

    @Test
    void stopsAfterTwentyPages_AC_015_2() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.searchProjects(any(), anyInt())).willReturn(new TrackerProjectPage(List.of(HR), false));

        TrackerProjectList list = service().listProjects();

        assertThat(list.outcome()).isEqualTo(Outcome.FOUND);
        assertThat(list.projects()).hasSize(TrackerProjectServiceImpl.MAX_PROJECT_PAGES);
        verify(jira, times(TrackerProjectServiceImpl.MAX_PROJECT_PAGES)).searchProjects(any(), anyInt());
    }

    @Test
    void answersDeniedWithoutCallingJiraWhenThereIsNoToken_AC_015_3() {
        given(serviceAccount.current()).willReturn(Optional.empty());

        TrackerProjectList list = service().listProjects();

        assertThat(list.outcome()).isEqualTo(Outcome.DENIED);
        assertThat(list.projects()).isEmpty();
        verifyNoInteractions(jira);
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void answersDeniedWithNoPartialListWhenALaterPageIsRefused_AC_015_4(int status) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.searchProjects(ACCOUNT, 0)).willReturn(new TrackerProjectPage(List.of(HR), false));
        given(jira.searchProjects(ACCOUNT, 1)).willThrow(new JiraRejectedException(status));

        TrackerProjectList list = service().listProjects();

        assertThat(list.outcome()).isEqualTo(Outcome.DENIED);
        assertThat(list.projects()).isEmpty();
    }

    @Test
    void answersUnavailableAndLogsNoTokenOrBody_AC_015_4_AC_015_6(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.searchProjects(ACCOUNT, 0)).willThrow(new JiraUnavailableException(503));

        TrackerProjectList list = service().listProjects();

        assertThat(list.outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThat(list.projects()).isEmpty();
        assertThat(output.getAll()).contains("Jira project list page 0").doesNotContain("secret-token");

        // A page answer that is neither a refusal nor a no-answer is also unavailable, logging only its class.
        willThrow(new IllegalStateException("planted-body")).given(jira).searchProjects(ACCOUNT, 0);
        assertThat(service().listProjects().outcome()).isEqualTo(Outcome.UNAVAILABLE);
        assertThat(output.getAll()).contains("IllegalStateException").doesNotContain("planted-body");
    }
}
