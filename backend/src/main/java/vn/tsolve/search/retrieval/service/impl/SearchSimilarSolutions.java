package vn.tsolve.search.retrieval.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.dto.SimilarSolution;
import vn.tsolve.ai.dto.SolutionContent;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.SimilarSolutions;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.embedding.service.impl.EmbeddingText;
import vn.tsolve.search.retrieval.repository.SolutionRetrievalRepository;
import vn.tsolve.search.scope.service.VisibleScope;

@Service
public class SearchSimilarSolutions implements SimilarSolutions {
    private final EmbeddingClient embeddings;
    private final AccountLookupService accounts;
    private final VisibleScope visibleScope;
    private final SolutionRetrievalRepository repository;

    public SearchSimilarSolutions(
            EmbeddingClient embeddings,
            AccountLookupService accounts,
            VisibleScope visibleScope,
            SolutionRetrievalRepository repository) {
        this.embeddings = embeddings;
        this.accounts = accounts;
        this.visibleScope = visibleScope;
        this.repository = repository;
    }

    @Override
    public Optional<SimilarSolution> closest(UUID viewerUserId, SolutionContent content) {
        if (viewerUserId == null || content == null) {
            throw new IllegalArgumentException("Viewer user id and content are required");
        }

        String vector = PgVector.literal(
                embeddings.embed(List.of(embeddingText(content))).getFirst());
        return accounts.findActive(viewerUserId)
                .map(visibleScope::of)
                .filter(scope -> !scope.isEmpty())
                .flatMap(scope -> repository.closestVisible(vector, scope.departmentIds(), scope.memberProjectIds()))
                .map(row -> new SimilarSolution(row.getTicketId(), row.getTitle(), row.getSimilarity()));
    }

    private static String embeddingText(SolutionContent content) {
        SolutionSections sections = content.sections();
        if (sections == null) {
            return EmbeddingText.of(content.summary(), content.description());
        }
        return EmbeddingText.of(
                content.summary(),
                content.description(),
                sections.symptoms(),
                sections.rootCause(),
                sections.resolutionSteps(),
                sections.workaround());
    }
}
