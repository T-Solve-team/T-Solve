package vn.tsolve.tracker.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;

/**
 * Runs the REMINDER_DUE step (AC-018.1, AC-018.7, TR2, TR9): checks {@code tsolve.assist} and existing reminder
 * comments before posting, merges {@code reminded} into {@code tsolve.assist}, and advances the row to CLOSE_DUE with
 * a REMINDED timeline event in one short transaction.
 *
 * <p>Not {@code @Transactional}: outbound Jira calls run outside database transactions (backend AGENTS §4); database
 * writes run in one short transaction via {@link CountdownTransactions}.
 */
@Component
class CountdownReminderStep {

    private static final Logger log = LoggerFactory.getLogger(CountdownReminderStep.class);

    private static final String PROJECT_TYPE_SERVICE_DESK = "service_desk";
    private static final String DEDUPE_REMINDED = "reminded";

    private final TicketTrackerClient jira;
    private final AssistIssueProperty assistProperty;
    private final SuggestionResultRepository suggestionResultRepository;
    private final IssueAssistRecorder recorder;
    private final CountdownTransactions transactions;

    CountdownReminderStep(
            TicketTrackerClient jira,
            AssistIssueProperty assistProperty,
            SuggestionResultRepository suggestionResultRepository,
            IssueAssistRecorder recorder,
            CountdownTransactions transactions) {
        this.jira = jira;
        this.assistProperty = assistProperty;
        this.suggestionResultRepository = suggestionResultRepository;
        this.recorder = recorder;
        this.transactions = transactions;
    }

    void run(
            SuggestionResult row,
            TrackerIssueState state,
            JiraAccount account,
            AutoClose autoClose,
            WorkingHours workingHours,
            Instant now) {
        if (row == null) {
            throw new IllegalArgumentException("Suggestion result row is required");
        }
        if (state == null) {
            throw new IllegalArgumentException("Issue state is required");
        }
        if (account == null) {
            throw new IllegalArgumentException("Jira account is required");
        }
        if (autoClose == null) {
            throw new IllegalArgumentException("AutoClose settings are required");
        }
        if (workingHours == null) {
            throw new IllegalArgumentException("Working hours are required");
        }
        if (now == null) {
            throw new IllegalArgumentException("Step time is required");
        }
        if (!autoClose.enabled()) {
            return;
        }

        String issueKey = row.getJiraIssueKey();
        Duration closeDelay = Duration.ofHours(autoClose.closeHours());
        AssistIssueProperty.State property = assistProperty.read(account, issueKey);

        Instant remindedAt;
        String reminderCommentId;
        Instant closeDueAt;
        if (property.reminded()) {
            remindedAt = property.remindedAt().orElse(now);
            reminderCommentId = row.getReminderCommentId();
            closeDueAt = workingHours.plus(remindedAt, closeDelay);
        } else {
            Optional<String> existingComment = jira.findComment(account, issueKey, ReminderText.PREFIX);
            if (existingComment.isPresent()) {
                remindedAt = now;
                reminderCommentId = existingComment.get();
                closeDueAt = workingHours.plus(remindedAt, closeDelay);
            } else {
                closeDueAt = workingHours.plus(now, closeDelay);
                List<String> paragraphs = ReminderText.paragraphs(
                        closeDueAt, workingHours.current().timeZone());
                boolean customerVisible = PROJECT_TYPE_SERVICE_DESK.equalsIgnoreCase(state.projectTypeKey());
                reminderCommentId = jira.addComment(account, issueKey, paragraphs, customerVisible);
                remindedAt = now;
            }
            assistProperty.writeReminded(account, issueKey, property.raw(), remindedAt);
        }

        Instant recordedAt = remindedAt;
        String recordedCommentId = reminderCommentId;
        Instant recordedCloseDue = closeDueAt;
        TimelineEvent event = new TimelineEvent(
                TimelineEventType.REMINDED,
                recordedAt,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                DEDUPE_REMINDED);
        transactions.run(() -> {
            if (suggestionResultRepository.markReminded(row.getId(), recordedAt, recordedCommentId, recordedCloseDue)
                    > 0) {
                recorder.record(issueKey, null, null, List.of(event));
                log.info("Recorded reminder for {} (state CLOSE_DUE)", issueKey);
            }
        });
    }
}
