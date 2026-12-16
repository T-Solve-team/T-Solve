package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.impl.IssueReportersImpl;

/** Triage T7 through the tracker's stored Reporter email (AC-011.12). */
class ReportedIssuesAdapterTest {

    private final SuggestionResultRepository repository = mock(SuggestionResultRepository.class);
    private final ReportedIssuesAdapter adapter = new ReportedIssuesAdapter(new IssueReportersImpl(repository));

    @Test
    void returnsTheIssueKeysOfTheEmailStripped_AC_011_12() {
        given(repository.findIssueKeysByReporterEmail("An@Example.test")).willReturn(List.of("ITSUP-1", "ITSUP-4"));

        assertThat(adapter.issueKeysReportedBy(" An@Example.test ")).isEqualTo(Set.of("ITSUP-1", "ITSUP-4"));
    }

    @Test
    void returnsNothingForABlankEmailWithoutReading_AC_011_12() {
        assertThat(adapter.issueKeysReportedBy(" ")).isEmpty();
        assertThat(adapter.issueKeysReportedBy(null)).isEmpty();
        verify(repository, never()).findIssueKeysByReporterEmail(anyString());
    }
}
