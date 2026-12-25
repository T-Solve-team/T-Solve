package vn.tsolve.tracker.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.ComplexReason;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.SuggestionClassification;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;

/**
 * What the suggestion job does with a stored suggestion (STORY-016): a Simple issue not asked first gets the Automatic
 * comment (AC-016.1); a Complex one gets no comment, its outcome and, except for ASSIST_OFF, a Resolver (AC-016.2).
 * A Complex issue that is already Done in Jira is handed to no one (AC-016.7); the poster checks a Simple one.
 * A hand-over that cannot reach Jira throws, so the job fails and is retried (AC-011.6); the hand-over's dedupe keys
 * keep a retry from recording twice.
 */
@Component
class IssueAssistRouting {

    private static final Logger log = LoggerFactory.getLogger(IssueAssistRouting.class);

    private final SuggestionResultRepository repository;
    private final IssueAssistPorts ports;
    private final IssueHandover handover;
    private final IssueAssistRecorder recorder;
    private final IssueStatusChangesImpl statusChanges;

    IssueAssistRouting(
            SuggestionResultRepository repository,
            IssueAssistPorts ports,
            IssueHandover handover,
            IssueAssistRecorder recorder,
            IssueStatusChangesImpl statusChanges) {
        this.repository = repository;
        this.ports = ports;
        this.handover = handover;
        this.recorder = recorder;
        this.statusChanges = statusChanges;
    }

    void route(UUID suggestionId) {
        Optional<SuggestionResult> found = repository.findById(suggestionId);
        if (found.isEmpty()) {
            return;
        }
        SuggestionResult row = found.get();
        String issueKey = row.getJiraIssueKey();
        if (row.getOutcome() != null || row.hasComment()) {
            log.info("Issue Assist already routed: {}", issueKey);
            return;
        }
        String classification = row.getClassification();
        if (classification == null && !row.hasSuggestion()) {
            return;
        }
        boolean simple =
                classification == null || SuggestionClassification.SIMPLE.name().equals(classification);
        if (simple && !row.isAskedBefore()) {
            ports.postAutomaticComment(suggestionId, issueKey);
            return;
        }
        ComplexReason reason = complexReason(row);
        log.info("Complex issue {}: {}", issueKey, reason);
        if (reason == ComplexReason.ASSIST_OFF || statusChanges.isDoneInJira(issueKey)) {
            recorder.record(issueKey, IssueOutcome.NO_SUGGESTION, null, List.of());
        } else if (reason == ComplexReason.BELOW_THRESHOLD) {
            handover.handOver(issueKey, IssueOutcome.NO_SUGGESTION, cause(reason));
        } else {
            // ASKED_BEFORE, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE, or a Complex issue stored with no reason.
            handover.handOver(issueKey, IssueOutcome.HANDED_TO_PERSON, cause(reason));
        }
    }

    // ASSIST_OFF is checked before ASKED_BEFORE (triage T4); an issue asked first is never answered (AC-011.8).
    private static ComplexReason complexReason(SuggestionResult row) {
        ComplexReason stored = parse(row.getComplexReason());
        if (stored != null) {
            return stored;
        }
        return row.isAskedBefore() ? ComplexReason.ASKED_BEFORE : null;
    }

    private static ComplexReason parse(String value) {
        if (value == null) {
            return null;
        }
        try {
            return ComplexReason.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String cause(ComplexReason reason) {
        return reason == null ? "COMPLEX" : "COMPLEX_" + reason.name();
    }
}
