package vn.tsolve.chatbot.source.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import vn.tsolve.common.security.TSolveUser;

public interface WikiSources {
    /** Passages the user may view, nearest to the shared 1024-dimensional bge-m3 vector, most similar first. */
    List<WikiPassage> nearest(TSolveUser user, float[] queryVector, double minSimilarity, int limit);

    /**
     * Passages of Company-wide Wiki documents only, for a question asked in Jira without a T-Solve user (chatbot
     * STORY-012, the MSG80 rule).
     */
    List<WikiPassage> nearestCompanyWide(float[] queryVector, double minSimilarity, int limit);

    /**
     * Soft routing: passages of documents of {@code documentTypes} first; when none passes {@code minSimilarity},
     * passages of every type. An empty set searches every type.
     */
    List<WikiPassage> nearest(
            TSolveUser user, float[] queryVector, double minSimilarity, int limit, Set<String> documentTypes);

    /** {@link #nearestCompanyWide(float[], double, int)} with the soft routing of the routed {@code nearest}. */
    List<WikiPassage> nearestCompanyWide(
            float[] queryVector, double minSimilarity, int limit, Set<String> documentTypes);

    /** Given ids the user cannot view: unknown, deleted, unpublished or inaccessible documents. */
    Set<UUID> unavailable(TSolveUser user, Set<UUID> wikiDocumentIds);

    record WikiPassage(UUID wikiDocumentId, String title, String text, double similarity) {}
}
