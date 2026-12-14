package vn.tsolve.tracker.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.tsolve.tracker.dto.ComplexReason;
import vn.tsolve.tracker.dto.IssueSuggestion;
import vn.tsolve.tracker.dto.PossibleDuplicate;
import vn.tsolve.tracker.dto.SuggestionClassification;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.SuggestionJobFailedException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.SuggestionCommentService;
import vn.tsolve.tracker.service.SuggestionJobService;
import vn.tsolve.tracker.service.SuggestionSearch;

// Not @Transactional: search may call the AI server, which must not run inside a transaction (AGENTS §4). The
// read and the conditional update each run in the repository's own transaction.
@Service
public class SuggestionJobServiceImpl implements SuggestionJobService {

    private static final Logger log = LoggerFactory.getLogger(SuggestionJobServiceImpl.class);

    private final SuggestionResultRepository repository;
    private final SuggestionSearch search;
    private final SuggestionCommentService comments;
    private final ReporterEmailReader reporterEmail;
    private final ObjectMapper json;

    public SuggestionJobServiceImpl(
            SuggestionResultRepository repository,
            SuggestionSearch search,
            SuggestionCommentService comments,
            ReporterEmailReader reporterEmail,
            ObjectMapper json) {
        this.repository = repository;
        this.search = search;
        this.comments = comments;
        this.reporterEmail = reporterEmail;
        this.json = json;
    }

    @Override
    public void run(UUID suggestionId) {
        SuggestionResult result;
        try {
            Optional<SuggestionResult> found = repository.findById(suggestionId);
            if (found.isEmpty()) {
                log.info("Suggestion job skipped, result gone: {}", suggestionId);
                return;
            }
            result = found.get();
        } catch (RuntimeException e) {
            throw failed(String.valueOf(suggestionId), e);
        }
        String issueKey = result.getJiraIssueKey();
        if (result.getReporterEmail() == null) {
            // Optional and never failing: stored once, before search, for triage's "issues I reported" (AC-011.12).
            reporterEmail.read(suggestionId, issueKey);
        }
        if (result.hasComment()) {
            log.info("Suggestion job skipped, comment already posted: {}", issueKey);
            return;
        }
        if (!result.hasSuggestion() && result.getClassification() != null) {
            // A Complex Issue stored with no suggested solution: search is not asked again (AC-011.7).
            log.info("Suggestion job skipped, classification already stored: {}", issueKey);
            return;
        }
        try {
            // A rerun of a job that stored the suggestion but could not post it only posts it (AC-011.7, AC-012.3),
            // and only for a Simple issue that was not asked first (AC-011.8, AC-016.2).
            Optional<String> stored = result.hasSuggestion()
                    ? Optional.of(result.getSuggestedSolution()).filter(text -> isPostable(result))
                    : suggest(result);
            if (stored.isPresent()) {
                comments.post(suggestionId, issueKey, stored.get());
            }
        } catch (RuntimeException e) {
            throw failed(issueKey, e);
        }
    }

    /**
     * The suggestion this run stored, or empty when there is none or another run stored one meanwhile. A COMPLEX
     * classification without a suggested solution is stored too and posts nothing (AC-011.5).
     */
    private Optional<String> suggest(SuggestionResult result) {
        String issueKey = result.getJiraIssueKey();
        Optional<IssueSuggestion> found = search.suggest(
                result.getProjectId(),
                issueKey,
                text(result.getIssueSummary()),
                text(result.getIssueDescription()),
                result.isAskedBefore());
        if (found.isEmpty()) {
            log.info("No suggestion for {}", issueKey);
            return Optional.empty();
        }
        IssueSuggestion suggestion = found.get();
        String suggestedSolution = isBlank(suggestion.suggestedSolution()) ? null : suggestion.suggestedSolution();
        SuggestionClassification classification = suggestion.classification();
        ComplexReason complexReason = suggestion.complexReason();
        if (classification == null && suggestedSolution != null) {
            // Triage still answers in the shape before TP1 (edge row 121): a suggestion is Simple as before, except
            // for an issue asked first, which triage will classify COMPLEX, ASKED_BEFORE (AC-011.8, triage T4).
            if (result.isAskedBefore()) {
                classification = SuggestionClassification.COMPLEX;
                complexReason = ComplexReason.ASKED_BEFORE;
            } else {
                classification = SuggestionClassification.SIMPLE;
            }
            log.info("Suggestion for {} has no classification, treated as {}", issueKey, classification);
        }
        if (suggestedSolution == null && classification == null) {
            log.info("No suggestion for {}", issueKey);
            return Optional.empty();
        }
        PossibleDuplicate duplicate = suggestion.possibleDuplicate();
        int changed = repository.fillSuggestion(
                issueKey,
                sourcesJson(suggestion),
                suggestedSolution,
                decimal(suggestion.confidence()),
                suggestion.bestTicketId(),
                suggestion.bestTicketScope(),
                classification == null ? null : classification.name(),
                complexReason == null ? null : complexReason.name(),
                duplicate == null ? null : duplicate.issueKey(),
                duplicate == null ? null : decimal(duplicate.similarity()));
        if (changed != 1) {
            log.info("Suggestion not stored, result changed meanwhile: {}", issueKey);
            return Optional.empty();
        }
        log.info("Suggestion stored: {} ({})", issueKey, classification);
        boolean postable = classification == SuggestionClassification.SIMPLE && !result.isAskedBefore();
        return postable ? Optional.ofNullable(suggestedSolution) : Optional.empty();
    }

    // A stored suggestion is posted only for a Simple issue (or one stored before classifications) not asked first.
    private static boolean isPostable(SuggestionResult result) {
        String classification = result.getClassification();
        return !result.isAskedBefore()
                && (classification == null || SuggestionClassification.SIMPLE.name().equals(classification));
    }

    // NUMERIC(4,3) columns: three decimals.
    private static BigDecimal decimal(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP);
    }

    // Only the error type, logged and carried: the original message may quote the issue text (Non-Functional 4).
    private static SuggestionJobFailedException failed(String issueKey, RuntimeException e) {
        String type = e.getClass().getSimpleName();
        log.warn("Suggestion job failed for {}: {}", issueKey, type);
        return new SuggestionJobFailedException(issueKey, type);
    }

    private String sourcesJson(IssueSuggestion suggestion) {
        try {
            return json.writeValueAsString(suggestion.sources());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Suggestion sources are not serializable");
        }
    }

    // Rows recorded before the issue text was stored have none (edge case 48).
    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
