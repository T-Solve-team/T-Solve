package vn.tsolve.wiki.service.impl;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.mapping;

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
import vn.tsolve.wiki.repository.AccessRepository.PassageText;

@Service
@Transactional(readOnly = true)
public class WikiSourcesImpl implements WikiSources {
    private static final int MAX_PASSAGES_PER_DOCUMENT = 3;
    private static final int MAX_CHARS_PER_DOCUMENT = 3000;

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
            if (!routed.isEmpty()) return passages(routed, vector);
        }
        return passages(repository.nearestVisible(user.id(), vector, minSimilarity, limit), vector);
    }

    @Override
    public List<WikiPassage> nearestCompanyWide(
            float[] queryVector, double minSimilarity, int limit, Set<String> documentTypes) {
        String vector = Arrays.toString(queryVector);
        // ponytail: falls back only when routing finds nothing; a weak routed hit still hides a better other-type one.
        if (!documentTypes.isEmpty()) {
            var routed = repository.nearestCompanyWideOfTypes(vector, minSimilarity, limit, documentTypes);
            if (!routed.isEmpty()) return passages(routed, vector);
        }
        return passages(repository.nearestCompanyWide(vector, minSimilarity, limit), vector);
    }

    private List<WikiPassage> passages(List<AccessRepository.PassageRow> rows, String vector) {
        if (rows.isEmpty()) return List.of();

        var ids = rows.stream().map(PassageText::getDocumentId).toList();
        var texts = repository.nearestPassages(ids, vector, MAX_PASSAGES_PER_DOCUMENT, MAX_CHARS_PER_DOCUMENT).stream()
                .collect(groupingBy(PassageText::getDocumentId, mapping(PassageText::getText, joining("\n\n"))));
        return rows.stream()
                .map(row -> new WikiPassage(
                        row.getDocumentId(),
                        row.getTitle(),
                        texts.getOrDefault(row.getDocumentId(), row.getText()),
                        row.getSimilarity()))
                .toList();
    }

    @Override
    public Set<UUID> unavailable(TSolveUser user, Set<UUID> wikiDocumentIds) {
        if (wikiDocumentIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> unavailable = new HashSet<>(wikiDocumentIds);
        unavailable.removeAll(repository.findAvailableSources(user.id(), wikiDocumentIds));
        return Set.copyOf(unavailable);
    }
}
