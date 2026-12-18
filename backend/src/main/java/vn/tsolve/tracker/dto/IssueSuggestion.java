package vn.tsolve.tracker.dto;

import java.util.List;
import java.util.UUID;

/**
 * What search suggests for a new issue (AC-011.4, triage TP1): the sources it used, the suggested solution text, the
 * Confidence, the best Ticket, the classification and its reason, and the Possible duplicate. Only the sources and the
 * suggested solution are always there; a COMPLEX classification may come with no suggested solution (AC-011.5).
 */
public record IssueSuggestion(
        List<SuggestionSource> sources,
        String suggestedSolution,
        Double confidence,
        UUID bestTicketId,
        String bestTicketScope,
        SuggestionClassification classification,
        ComplexReason complexReason,
        PossibleDuplicate possibleDuplicate) {

    public IssueSuggestion {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    /** The shape before TP1 (no classification): kept so triage's {@code SuggestionGenerator} compiles unchanged. */
    public IssueSuggestion(List<SuggestionSource> sources, String suggestedSolution) {
        this(sources, suggestedSolution, null, null, null, null, null, null);
    }
}
