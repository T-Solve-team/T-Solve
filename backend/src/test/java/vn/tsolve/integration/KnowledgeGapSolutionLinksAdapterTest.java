package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.ticket.service.SolutionUses;
import vn.tsolve.ticket.service.impl.SolutionUseServiceImpl;

class KnowledgeGapSolutionLinksAdapterTest {

    private static final UUID ACCOUNT_ID = UUID.fromString("55210000-0000-0000-0000-000000000001");
    private static final UUID SOLUTION_ID = UUID.fromString("55210000-0000-0000-0000-000000000002");

    private final SolutionUses solutionUses = mock(SolutionUses.class);
    private final KnowledgeGapSolutionLinksAdapter adapter = new KnowledgeGapSolutionLinksAdapter(solutionUses);

    @Test
    void returnsTheTitleOfAnOpenablePublishedSolution_AC_005_1() {
        when(solutionUses.publishedTitle(ACCOUNT_ID, SOLUTION_ID)).thenReturn(Optional.of("Reset VPN token"));

        assertThat(adapter.solution(ACCOUNT_ID, SOLUTION_ID)).contains("Reset VPN token");
        verify(solutionUses).publishedTitle(ACCOUNT_ID, SOLUTION_ID);
        verifyNoMoreInteractions(solutionUses);
    }

    @Test
    void returnsEmptyForASolutionTheAccountCannotOpen_AC_005_3() {
        when(solutionUses.publishedTitle(ACCOUNT_ID, SOLUTION_ID)).thenReturn(Optional.empty());

        assertThat(adapter.solution(ACCOUNT_ID, SOLUTION_ID)).isEmpty();
        verify(solutionUses).publishedTitle(ACCOUNT_ID, SOLUTION_ID);
        verifyNoMoreInteractions(solutionUses);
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
