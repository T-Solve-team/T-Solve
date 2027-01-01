package vn.tsolve.tracker.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.exception.IssueAssistActionException.Failure;
import vn.tsolve.tracker.service.IssueAssistNotifier;

class TrackerDtoTest {

    @Test
    void smallDtosKeepTheTokenOutOfToStringDefaultMissingValuesAndTheNotifierDefaultsItsText_NFR_9_AC_011_1() {
        JiraAccount account = new JiraAccount("https://acme.atlassian.net", "cloud", "secret-token");

        assertThat(account.toString()).contains("https://acme.atlassian.net").doesNotContain("secret-token");

        // IssueSuggestion defaults missing sources; the short constructor leaves the classification empty.
        IssueSuggestion shortForm = new IssueSuggestion(null, "answer");
        IssueSuggestion full = new IssueSuggestion(List.of(), "answer", null, null, null, null, null, null);

        assertThat(shortForm.sources()).isEmpty();
        assertThat(shortForm.suggestedSolution()).isEqualTo("answer");
        assertThat(shortForm.classification()).isNull();
        assertThat(full.sources()).isEmpty();

        // The created-issue payload reads labels and summary and treats missing ones as empty (AC-011.1).
        IssueCreatedPayload.Project project = new IssueCreatedPayload.Project("ITSUP");
        IssueCreatedPayload withLabels = new IssueCreatedPayload(new IssueCreatedPayload.Issue(
                "ITSUP-1", new IssueCreatedPayload.Fields(project, "Printer", null, List.of("a", "b"), null)));
        IssueCreatedPayload without = new IssueCreatedPayload(new IssueCreatedPayload.Issue(
                "ITSUP-2", new IssueCreatedPayload.Fields(project, null, null, null, null)));

        assertThat(withLabels.hasLabel("a")).isTrue();
        assertThat(withLabels.hasLabel("c")).isFalse();
        assertThat(withLabels.summary()).isEqualTo("Printer");
        assertThat(without.hasLabel("a")).isFalse();
        assertThat(without.summary()).isEmpty();

        // The action exception carries its failure without an issue key; the notifier defaults the text.
        IssueAssistActionException withoutKey = new IssueAssistActionException(Failure.REFUSED);
        assertThat(withoutKey.getFailure()).isEqualTo(Failure.REFUSED);
        assertThat(withoutKey.getIssueKey()).isNull();

        IssueAssistNotifier notifier = mock(IssueAssistNotifier.class, CALLS_REAL_METHODS);
        IssueNotice notice = new IssueNotice("ITSUP-1", "t", "ITSUP");
        Set<UUID> recipients = Set.of(UUID.randomUUID());
        org.mockito.Mockito.doNothing().when(notifier).handedOver(notice, recipients, null, "key");
        notifier.handedOver(notice, recipients, "key");

        verify(notifier).handedOver(notice, recipients, null, "key");
    }
}
