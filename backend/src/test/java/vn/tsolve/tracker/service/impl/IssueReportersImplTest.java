package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import vn.tsolve.tracker.repository.SuggestionResultRepository;

class IssueReportersImplTest {

    private final SuggestionResultRepository repository = mock(SuggestionResultRepository.class);
    private final IssueReportersImpl reporters = new IssueReportersImpl(repository);

    @Test
    void returnsTheKeysOfIssuesReportedByTheStrippedEmailAndNothingForABlankOne() {
        given(repository.findIssueKeysByReporterEmail("rep@acme.com")).willReturn(List.of("ITSUP-1", "ITSUP-2"));

        assertThat(reporters.issueKeysReportedBy("  rep@acme.com ")).containsExactlyInAnyOrder("ITSUP-1", "ITSUP-2");
        assertThat(reporters.issueKeysReportedBy(null)).isEqualTo(Set.of());
        assertThat(reporters.issueKeysReportedBy(" ")).isEmpty();
    }
}
