package vn.tsolve.tracker.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.tracker.dto.IssueSuggestion;

/**
 * The AI Solution Suggestion for a new issue: retrieval, relevance threshold and LLM text. Declared here because the
 * tracker calls it (spec: Required from other modules); triage's {@code SuggestionGenerator} implements it.
 */
public interface SuggestionSearch {

    /**
     * A suggestion for the issue, or empty when no source passes the relevance threshold. Throws when search fails
     * or does not answer in time.
     */
    Optional<IssueSuggestion> suggest(UUID projectId, String summary, String description);

    /**
     * The suggestion with the issue key and whether the Reporter already asked T-Solve (AC-011.8, triage TP1). Until
     * triage overrides it, the three-argument method answers with no classification.
     */
    default Optional<IssueSuggestion> suggest(
            UUID projectId, String issueKey, String summary, String description, boolean askedBefore) {
        return suggest(projectId, summary, description);
    }
}
