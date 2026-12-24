package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.ticket.service.SolutionUses;
import vn.tsolve.ticket.service.impl.SolutionUseServiceImpl;

class KnowledgeGapSolutionLinksAdapterTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("55210000-0000-0000-0000-000000000001");
    private static final UUID SOLUTION_ID = UUID.fromString("55210000-0000-0000-0000-000000000002");

    private final SolutionUses solutionUses = mock(SolutionUses.class);
    private final KnowledgeGapSolutionLinksAdapter adapter = new KnowledgeGapSolutionLinksAdapter(solutionUses);

    @ParameterizedTest
    @MethodSource("solutionTitles")
    void delegatesPublishedSolutionTitleOrEmpty_AC_005_1_AC_005_3(Optional<String> expected) {
        when(solutionUses.publishedTitle(ACCOUNT_ID, SOLUTION_ID)).thenReturn(expected);

        assertThat(adapter.solution(ACCOUNT_ID, SOLUTION_ID)).isEqualTo(expected);
        verify(solutionUses).publishedTitle(ACCOUNT_ID, SOLUTION_ID);
        verifyNoMoreInteractions(solutionUses);
    }

    private static Stream<Optional<String>> solutionTitles() {
        return Stream.of(Optional.of("Reset VPN token"), Optional.empty());
    }

    @Test
    void ticketModuleDoesNotImplementAKnowledgeGapPort_BUG_444() {
        assertThat(GapSolutionLinks.class.isAssignableFrom(SolutionUseServiceImpl.class))
                .isFalse();
        assertThat(SolutionUseServiceImpl.class.getInterfaces())
                .noneMatch(iface -> iface.getPackageName().startsWith("vn.tsolve.knowledgegap"));
        assertThat(GapSolutionLinks.class.isAssignableFrom(KnowledgeGapSolutionLinksAdapter.class))
                .isTrue();
    }
}
