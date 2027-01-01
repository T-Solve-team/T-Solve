package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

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
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.service.JiraServiceAccount;

/** STORY-013: the issue types of a project; a failure is an outcome, never an exception. */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class TrackerProjectIssueTypesTest {

    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "app-token");

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Test
    void answersTheTypesOfTheProject_AC_013_14() {
        List<TrackerIssueType> types = List.of(new TrackerIssueType("10015", "Task", false, 0));
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.projectIssueTypes(ACCOUNT, "DP")).willReturn(types);

        assertThat(service().issueTypes("DP")).isEqualTo(new TrackerIssueTypes(Outcome.FOUND, types));
    }

    @Test
    void answersDeniedWithoutAServiceAccount_AC_013_15() {
        given(serviceAccount.current()).willReturn(Optional.empty());

        assertThat(service().issueTypes("DP")).isEqualTo(TrackerIssueTypes.failed(Outcome.DENIED));
        verifyNoInteractions(jira);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void answersTheOutcomeOfAFailureAndLogsNoBodyOrToken_AC_013_15(
            RuntimeException failure, Outcome expected, CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.projectIssueTypes(ACCOUNT, "DP")).willThrow(failure);

        assertThat(service().issueTypes("DP")).isEqualTo(TrackerIssueTypes.failed(expected));
        assertThat(output.getAll())
                .contains("DP")
                .doesNotContain("planted-body")
                .doesNotContain("app-token");
    }

    private static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new JiraRejectedException(404), Outcome.NOT_FOUND),
                Arguments.of(new JiraRejectedException(403), Outcome.DENIED),
                Arguments.of(new JiraUnavailableException(503), Outcome.UNAVAILABLE),
                Arguments.of(new JiraUnavailableException(0), Outcome.UNAVAILABLE),
                Arguments.of(new IllegalStateException("planted-body"), Outcome.UNAVAILABLE));
    }

    private TrackerProjectServiceImpl service() {
        return new TrackerProjectServiceImpl(serviceAccount, jira);
    }
}
