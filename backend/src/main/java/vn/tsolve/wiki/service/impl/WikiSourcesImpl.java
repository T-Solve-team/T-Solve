package vn.tsolve.wiki.service.impl;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.chatbot.source.service.WikiSources;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.wiki.repository.AccessRepository;

@Service
@Transactional(readOnly = true)
public class WikiSourcesImpl implements WikiSources {
    private final AccessRepository repository;

    public WikiSourcesImpl(AccessRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<WikiPassage> nearest(TSolveUser user, float[] queryVector, double minSimilarity, int limit) {
        return nearest(user, queryVector, minSimilarity, limit, Set.of());
    }

    @Override
    public List<WikiPassage> nearestCompanyWide(float[] queryVector, double minSimilarity, int limit) {
        return nearestCompanyWide(queryVector, minSimilarity, limit, Set.of());
    }

    @Override
    public List<WikiPassage> nearest(
            TSolveUser user, float[] queryVector, double minSimilarity, int limit, Set<String> documentTypes) {
        String vector = Arrays.toString(queryVector);
        if (!documentTypes.isEmpty()) {
            var routed = repository.nearestVisibleOfTypes(user.id(), vector, minSimilarity, limit, documentTypes);
            if (!routed.isEmpty()) return passages(routed);
        }
        return passages(repository.nearestVisible(user.id(), vector, minSimilarity, limit));
    }

    @Override
    public List<WikiPassage> nearestCompanyWide(
            float[] queryVector, double minSimilarity, int limit, Set<String> documentTypes) {
        String vector = Arrays.toString(queryVector);
        // ponytail: falls back only when routing finds nothing; a weak routed hit still hides a better other-type one.
        if (!documentTypes.isEmpty()) {
            var routed = repository.nearestCompanyWideOfTypes(vector, minSimilarity, limit, documentTypes);
            if (!routed.isEmpty()) return passages(routed);
        }
        return passages(repository.nearestCompanyWide(vector, minSimilarity, limit));
    }

    private static List<WikiPassage> passages(List<AccessRepository.PassageRow> rows) {
        return rows.stream()
                .map(row -> new WikiPassage(row.getDocumentId(), row.getTitle(), row.getText(), row.getSimilarity()))
                .toList();
    }

    @Override
    public Set<UUID> unavailable(TSolveUser user, Set<UUID> wikiDocumentIds) {
        if (wikiDocumentIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> unavailable = new HashSet<>(wikiDocumentIds);
        unavailable.removeAll(repository.findAvailableDocuments(user.id(), wikiDocumentIds));
        return Set.copyOf(unavailable);
    }
}
