package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
    private static final JiraAccount ACCOUNT = new JiraAccount(
            "https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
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

    @Test
    void storesNothingWhenJiraHidesTheEmail_AC_011_12() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state("acc-reporter"));
        given(jira.userEmail(ACCOUNT, "acc-reporter")).willReturn(Optional.empty());

        reader().read(SUGGESTION_ID, "ITSUP-1");

        verify(repository, never()).storeReporterEmail(any(), anyString());
    }

    @Test
    void storesNothingForAnIssueWithNoReporter_E122() {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state(null));

        reader().read(SUGGESTION_ID, "ITSUP-1");

        verify(jira, never()).userEmail(any(), any());
        verifyNoInteractions(repository);
    }

    @Test
    void goesOnWhenJiraIsUnavailable_E122(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state("acc-reporter"));
        given(jira.userEmail(ACCOUNT, "acc-reporter")).willThrow(new JiraUnavailableException(503));

        assertThatCode(() -> reader().read(SUGGESTION_ID, "ITSUP-1")).doesNotThrowAnyException();

        verifyNoInteractions(repository);
        assertThat(output).contains("ITSUP-1").contains("JiraUnavailableException");
    }

    @Test
    void goesOnWithNoServiceAccount_AC_011_12() {
        given(serviceAccount.current()).willReturn(Optional.empty());

        assertThatCode(() -> reader().read(SUGGESTION_ID, "ITSUP-1")).doesNotThrowAnyException();

        verifyNoInteractions(jira, repository);
    }

    @Test
    void goesOnWhenTheEmailCannotBeStored_AC_011_12(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, "ITSUP-1")).willReturn(state("acc-reporter"));
        given(jira.userEmail(ACCOUNT, "acc-reporter")).willReturn(Optional.of(EMAIL));
        given(repository.storeReporterEmail(SUGGESTION_ID, EMAIL))
                .willThrow(new IllegalStateException("could not store " + EMAIL));

        assertThatCode(() -> reader().read(SUGGESTION_ID, "ITSUP-1")).doesNotThrowAnyException();

        assertThat(output).doesNotContain(EMAIL);
    }

    private ReporterEmailReader reader() {
        return new ReporterEmailReader(serviceAccount, jira, repository);
    }

    private static TrackerIssueState state(String reporter) {
        return new TrackerIssueState("new", "Medium", null, reporter, "ITSUP", "software");
    }
}
