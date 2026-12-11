package vn.tsolve.integration;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.ticket.service.SolutionUses;

/**
 * Bridges knowledge-gap's {@link GapSolutionLinks} port (AC-005.1, AC-005.3; OD7-A, OD8-A) to ticket-repository's
 * {@link SolutionUses#publishedTitle(UUID, UUID)} read (AC-014.6, AC-008.1), keeping the ticket module independent of
 * knowledge-gap.
 */
@Component
public class KnowledgeGapSolutionLinksAdapter implements GapSolutionLinks {

    private final SolutionUses solutionUses;

    public KnowledgeGapSolutionLinksAdapter(SolutionUses solutionUses) {
        this.solutionUses = solutionUses;
    }

    @Override
    public Optional<String> solution(UUID accountId, UUID solutionId) {
        return solutionUses.publishedTitle(accountId, solutionId);
    }
}
