package vn.tsolve.search.query.service.impl;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.search.embedding.repository.PgVector;
import vn.tsolve.search.query.dto.RankFilter;
import vn.tsolve.search.query.dto.RankedPage;
import vn.tsolve.search.query.mapper.TicketSearchResultMapper;
import vn.tsolve.search.query.repository.TicketRankingRepository;
import vn.tsolve.search.query.repository.TicketRankingRepository.RankedRow;
import vn.tsolve.search.query.service.TicketRankingService;
import vn.tsolve.search.scope.service.VisibleScope.Scope;

@Service
public class TicketRankingServiceImpl implements TicketRankingService {
    private final EmbeddingClient embeddings;
    private final TicketRankingRepository repository;
    private final TicketSearchResultMapper mapper;
    private final double minSimilarity;

    public TicketRankingServiceImpl(
            EmbeddingClient embeddings,
            TicketRankingRepository repository,
            TicketSearchResultMapper mapper,
            @Value("${SEARCH_MIN_SIMILARITY:0.5}") double minSimilarity) {
        this.embeddings = embeddings;
        this.repository = repository;
        this.mapper = mapper;
        this.minSimilarity = minSimilarity;
    }

    @Override
    public RankedPage rank(String text, String keywordText, RankFilter filter, Scope scope, Pageable page) {
        String department = Objects.toString(filter.departmentId(), null);
        String project = Objects.toString(filter.projectId(), null);
        String writer = scope.writerId().map(UUID::toString).orElse(null);
        String from = Objects.toString(filter.resolvedFrom(), null);
        String to = Objects.toString(filter.resolvedTo(), null);
        List<float[]> vectors;
        try {
            vectors = embeddings.embed(List.of(text));
        } catch (AiUnavailableException unavailable) {
            Page<RankedRow> rows = repository.keyword(
                    scope.departmentIds(),
                    scope.memberProjectIds(),
                    department,
                    project,
                    filter.source(),
                    filter.status(),
                    filter.scope(),
                    filter.mine(),
                    writer,
                    from,
                    to,
                    keyword(keywordText),
                    page);
            return new RankedPage(rows.map(mapper::toResponse), true);
        }
        Page<RankedRow> rows = repository.semantic(
                scope.departmentIds(),
                scope.memberProjectIds(),
                department,
                project,
                filter.source(),
                filter.status(),
                filter.scope(),
                filter.mine(),
                writer,
                from,
                to,
                PgVector.literal(vectors.getFirst()),
                minSimilarity,
                page);
        return new RankedPage(rows.map(mapper::toResponse), false);
    }

    private static String keyword(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
