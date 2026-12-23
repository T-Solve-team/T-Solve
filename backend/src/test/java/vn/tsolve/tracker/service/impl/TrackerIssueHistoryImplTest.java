package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueRecord;
import vn.tsolve.tracker.dto.TrackerIssueRecordPage;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.exception.TrackerUnavailableException;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class TrackerIssueHistoryImplTest {

    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant SINCE = Instant.parse("2026-12-20T10:15:30Z");
    private static final Instant BEFORE = SINCE.minusSeconds(1);

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Test
    void readsEveryPageAndKeepsTheLatestStateOfAnIssue_AC_022_1() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        var first = issue("SUP-1", SINCE, null, null);
        var moved = issue("SUP-1", SINCE, SINCE.plusSeconds(60), SINCE.plusSeconds(60));
        var second = issue("SUP-2", SINCE.plusSeconds(5), null, null);
        given(jira.issuesSince(ACCOUNT, "SUP", SINCE, null))
                .willReturn(new TrackerIssueRecordPage(List.of(first), "page-2"));
        given(jira.issuesSince(ACCOUNT, "SUP", SINCE, "page-2"))
                .willReturn(new TrackerIssueRecordPage(List.of(moved, second), null));

        assertThat(history().issues("SUP", SINCE)).containsExactly(moved, second);
    }

    @Test
    void leavesOutIssuesWithNothingNewSinceTheGivenTime_AC_022_1() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        var old = issue("SUP-1", BEFORE, BEFORE, BEFORE);
        var created = issue("SUP-2", SINCE, null, null);
        var resolved = issue("SUP-3", BEFORE, SINCE, null);
        var reopened = issue("SUP-4", BEFORE, null, SINCE);
        given(jira.issuesSince(ACCOUNT, "SUP", SINCE, null))
                .willReturn(new TrackerIssueRecordPage(List.of(old, created, resolved, reopened), null));

        assertThat(history().issues("SUP", SINCE)).containsExactly(created, resolved, reopened);
    }

    @Test
    void readsAtMostFiftyPages_AC_022_2(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issuesSince(any(), any(), any(), any()))
                .willReturn(new TrackerIssueRecordPage(List.of(issue("SUP-1", SINCE, null, null)), "more"));

        assertThat(history().issues("SUP", SINCE)).hasSize(1);
        verify(jira, times(50)).issuesSince(any(), any(), any(), any());
        assertThat(output).contains("SUP: stopped after page 50");
    }

    @Test
    void failsWithoutAJiraAccount_AC_022_3() {
        given(serviceAccount.current()).willReturn(Optional.empty());

        assertThatThrownBy(() -> history().issues("SUP", SINCE)).isInstanceOf(TrackerUnavailableException.class);
        verifyNoInteractions(jira);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void failsWhenAnyPageFailsAndLogsKeyPageAndStatusOnly_AC_022_3(
            RuntimeException failure, int status, CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issuesSince(ACCOUNT, "SUP", SINCE, null))
                .willReturn(new TrackerIssueRecordPage(List.of(issue("SUP-1", SINCE, null, null)), "page-2"));
        given(jira.issuesSince(ACCOUNT, "SUP", SINCE, "page-2")).willThrow(failure);

        assertThatThrownBy(() -> history().issues("SUP", SINCE))
                .isInstanceOf(TrackerUnavailableException.class)
                .hasNoCause();
        assertThat(output)
                .contains("Jira issue history SUP: page 2 failed (status " + status + ")")
                .doesNotContain("secret-token", "acc-an", "SUP-1");
    }

    private static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new JiraRejectedException(403), 403),
                Arguments.of(new JiraUnavailableException(503), 503),
                Arguments.of(new JiraUnavailableException(0), 0));
    }

    private TrackerIssueHistoryImpl history() {
        return new TrackerIssueHistoryImpl(serviceAccount, jira);
    }

    private static TrackerIssueRecord issue(String key, Instant created, Instant resolved, Instant categoryChanged) {
        return new TrackerIssueRecord(
                key, created, resolved, resolved == null ? "new" : "done", categoryChanged, "acc-an");
    }
}
