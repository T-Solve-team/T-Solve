package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import java.util.UUID;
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
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class ReporterEmailReaderTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final String EMAIL = "an.nguyen@example.test";

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private SuggestionResultRepository repository;

    @Test
    void storesTheReportersEmailOnce_AC_011_12(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state("acc-reporter"));
        given(jira.userEmail(ACCOUNT, "acc-reporter")).willReturn(Optional.of(" " + EMAIL + " "));
        given(repository.storeReporterEmail(SUGGESTION_ID, EMAIL)).willReturn(1);

        reader().read(SUGGESTION_ID, "ITSUP-1");

        verify(repository).storeReporterEmail(SUGGESTION_ID, EMAIL);
        assertThat(output).contains("ITSUP-1").doesNotContain(EMAIL);
    }

    static Stream<Arguments> readsThatStoreNothing() {
        return Stream.of(
                // case, has service account, reporter, email answer (null = Jira unavailable), reads issue, asks email
                Arguments.of("Jira hides the email", true, "acc-hidden", Optional.empty(), true, true),
                Arguments.of("issue has no reporter", true, null, Optional.empty(), true, false),
                Arguments.of("Jira unavailable", true, "acc-down", null, true, true),
                Arguments.of("no service account", false, null, Optional.empty(), false, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readsThatStoreNothing")
    void storesNothingAndGoesOnWhenJiraHidesTheEmailHasNoReporterIsUnavailableOrThereIsNoServiceAccount_AC_011_12_E122(
            String caseName,
            boolean hasAccount,
            String reporter,
            Optional<String> email,
            boolean readsIssue,
            boolean asksEmail,
            CapturedOutput output) {
        given(serviceAccount.current()).willReturn(hasAccount ? Optional.of(ACCOUNT) : Optional.empty());
        if (readsIssue) {
            given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state(reporter));
        }
        if (asksEmail && email != null) {
            given(jira.userEmail(ACCOUNT, reporter)).willReturn(email);
        } else if (asksEmail) {
            given(jira.userEmail(ACCOUNT, reporter)).willThrow(new JiraUnavailableException(503));
        }

        assertThatCode(() -> reader().read(SUGGESTION_ID, "ITSUP-1")).doesNotThrowAnyException();

        if (!readsIssue) {
            verifyNoInteractions(jira);
        }
        if (!asksEmail) {
            verify(jira, never()).userEmail(any(), any());
        }
        verifyNoInteractions(repository);
        if (email == null) {
            assertThat(output).contains("ITSUP-1").contains("JiraUnavailableException");
        }
    }

    private ReporterEmailReader reader() {
        return new ReporterEmailReader(serviceAccount, jira, repository);
    }

    private static TrackerIssueState state(String reporter) {
        return new TrackerIssueState("new", "Medium", null, reporter, "ITSUP", "software");
    }
}
