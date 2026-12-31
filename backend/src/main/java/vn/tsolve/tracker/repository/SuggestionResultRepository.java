package vn.tsolve.tracker.repository;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.entity.SuggestionResult;

public interface SuggestionResultRepository extends JpaRepository<SuggestionResult, UUID> {

    Optional<SuggestionResult> findByJiraIssueKey(String jiraIssueKey);

    /** Both channels lock the same suggestion before touching either token, after the Jira read. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from SuggestionResult r
             where r.id = :id and r.reporterAnswer is null
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
            """)
    Optional<SuggestionResult> lockForAnswer(@Param("id") UUID id);

    /**
     * Stores what search returned (AC-011.4): the sources, the suggested solution (null when a COMPLEX classification
     * came without one, AC-011.5), the Confidence, the best Ticket, the classification and its reason, and the Possible
     * duplicate. Only while the issue has neither a suggestion nor a classification, so a retried or parallel job never
     * overwrites one (AC-011.7). Returns the number of rows changed: 0 when the row is gone or already filled.
     */
    @Transactional
    @Modifying
    @Query("""
            update SuggestionResult r
               set r.sourcesUsed = :sourcesUsed, r.suggestedSolution = :suggestedSolution,
                   r.confidence = :confidence, r.bestTicketId = :bestTicketId, r.bestTicketScope = :bestTicketScope,
                   r.classification = :classification, r.complexReason = :complexReason,
                   r.duplicateIssueKey = :duplicateIssueKey, r.duplicateSimilarity = :duplicateSimilarity
             where r.jiraIssueKey = :jiraIssueKey and r.suggestedSolution is null and r.classification is null
            """)
    int fillSuggestion(
            @Param("jiraIssueKey") String jiraIssueKey,
            @Param("sourcesUsed") String sourcesUsed,
            @Param("suggestedSolution") String suggestedSolution,
            @Param("confidence") BigDecimal confidence,
            @Param("bestTicketId") UUID bestTicketId,
            @Param("bestTicketScope") String bestTicketScope,
            @Param("classification") String classification,
            @Param("complexReason") String complexReason,
            @Param("duplicateIssueKey") String duplicateIssueKey,
            @Param("duplicateSimilarity") BigDecimal duplicateSimilarity);

    /**
     * True when a Ticket source stored with the suggestion has Solution scope PROJECT (triage AC-005.15). Read at post
     * time, so a suggestion stored before that filter existed never reaches a public comment (BUG-527). Unreadable
     * sources count as none.
     */
    @Query(value = """
            select exists (
                select 1
                  from suggestion_result r
                  cross join lateral jsonb_array_elements(case when jsonb_typeof(r.sources_used) = 'array'
                                                               then r.sources_used
                                                               else cast('[]' as jsonb) end) s
                  join ticket t on cast(t.public_id as text) = s ->> 'id'
                 where r.suggestion_id = :id
                   and s ->> 'type' = 'TICKET'
                   and t.solution_scope = 'PROJECT')
            """, nativeQuery = true)
    boolean hasProjectScopeSource(@Param("id") UUID id);

    /** The sources and suggested solution only, with no classification fields (the shape before TP1). */
    default int fillSuggestion(String jiraIssueKey, String sourcesUsed, String suggestedSolution) {
        return fillSuggestion(jiraIssueKey, sourcesUsed, suggestedSolution, null, null, null, null, null, null, null);
    }

    /**
     * Records the MSG80 comment only while the result has none, so a rerun never replaces it (AC-012.3, AC-012.4).
     * Returns the number of rows changed: 0 when the row is gone or already has a comment.
     */
    @Transactional
    @Modifying
    @Query("""
            update SuggestionResult r
               set r.jiraCommentId = :commentId, r.commentedAt = :commentedAt
             where r.id = :id and r.jiraCommentId is null
            """)
    int markCommented(
            @Param("id") UUID id, @Param("commentId") String commentId, @Param("commentedAt") Instant commentedAt);

    /**
     * Records the Reporter's answer ({@code YES} or {@code NO}, see {@code AnswerKind}) only while none is stored, so
     * a second link or tab never replaces it (AC-017.1, AC-017.2, AC-017.4). Returns 1 when recorded, 0 otherwise.
     *
     * <p>The same statement stops a running countdown: the hand-over or the close that follows may have to wait for
     * Jira, and no reminder or close for no response may come in between (BUG-503).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.reporterAnswer = :answer,
                   r.answeredAt = :answeredAt,
                   r.countdownState = case
                       when r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE') then 'STOPPED'
                       else r.countdownState end,
                   r.countdownClaimedUntil = null
             where r.id = :id and r.reporterAnswer is null
            """)
    int recordAnswer(@Param("id") UUID id, @Param("answer") String answer, @Param("answeredAt") Instant answeredAt);

    /** Marks the Not solved reason as given once; a second reason changes nothing (AC-017.3, edge row 116). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.reasonAt = :reasonAt where r.id = :id and r.reasonAt is null")
    int markReasonGiven(@Param("id") UUID id, @Param("reasonAt") Instant reasonAt);

    /** Issue keys whose stored Reporter email equals {@code email}, ignoring case (AC-011.12; triage T7). */
    @Query("select r.jiraIssueKey from SuggestionResult r where lower(r.reporterEmail) = lower(:email)")
    List<String> findIssueKeysByReporterEmail(@Param("email") String email);

    /** Stores the Reporter's email once; a rerun of the job never replaces it (AC-011.12). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.reporterEmail = :email where r.id = :id and r.reporterEmail is null")
    int storeReporterEmail(@Param("id") UUID id, @Param("email") String email);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.outcome = :outcome where r.id = :id")
    int updateOutcome(@Param("id") UUID id, @Param("outcome") IssueOutcome outcome);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.resolverId = :resolverId where r.id = :id")
    int updateResolver(@Param("id") UUID id, @Param("resolverId") UUID resolverId);

    /**
     * Sets the countdown to PENDING from the Automatic comment time only when {@code countdownState} is null: AC-016.3
     * allows one Automatic comment per Issue, so a COMMENTED after STOPPED or FINISHED is not expected.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = 'PENDING', r.countdownFrom = :countdownFrom
             where r.id = :id and r.countdownState is null
            """)
    int markCountdownPending(@Param("id") UUID id, @Param("countdownFrom") Instant countdownFrom);

    /** Stops a running countdown (PENDING, REMINDER_DUE or CLOSE_DUE) when the outcome leaves WAITING_FOR_REPORTER. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = 'STOPPED', r.countdownClaimedUntil = null
             where r.id = :id and r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE')
            """)
    int stopRunningCountdown(@Param("id") UUID id);

    /**
     * Holds the Possible duplicate decision for one caller while it calls Jira, so two people cannot decide it at the
     * same moment (BUG-582). Zero rows when it is decided or held; a claim nobody released ends at {@code claimedUntil}.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.duplicateClaimedUntil = :claimedUntil
             where r.id = :id
               and r.duplicateDecision is null
               and (r.duplicateClaimedUntil is null or r.duplicateClaimedUntil < :now)
            """)
    int claimDuplicateDecision(
            @Param("id") UUID id, @Param("now") Instant now, @Param("claimedUntil") Instant claimedUntil);

    /**
     * The same claim for a dismissal. It may be repeated to send a missing Automatic comment, so only a confirmed
     * duplicate or another caller's claim refuses it; two overlapping dismissals never post two comments (AC-016.3).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.duplicateClaimedUntil = :claimedUntil
             where r.id = :id
               and (r.duplicateDecision is null or r.duplicateDecision <> 'CONFIRMED')
               and (r.duplicateClaimedUntil is null or r.duplicateClaimedUntil < :now)
            """)
    int claimDuplicateDismissal(
            @Param("id") UUID id, @Param("now") Instant now, @Param("claimedUntil") Instant claimedUntil);

    /** Ends the claim of a duplicate decision, whether the decision was stored or not. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.duplicateClaimedUntil = null where r.id = :id")
    int releaseDuplicateClaim(@Param("id") UUID id);

    /** Records a confirmed Possible duplicate decision once (AC-020.1). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.duplicateDecision = 'CONFIRMED'
             where r.id = :id and (r.duplicateDecision is null or r.duplicateDecision <> 'CONFIRMED')
            """)
    int markDuplicateConfirmed(@Param("id") UUID id);

    /** Records a dismissed Possible duplicate decision only while undecided, never overwriting CONFIRMED (AC-020.2). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.duplicateDecision = 'DISMISSED'
             where r.id = :id and r.duplicateDecision is null
            """)
    int markDuplicateDismissed(@Param("id") UUID id);

    interface PendingCountdown {
        UUID getId();

        UUID getProjectId();

        String getJiraIssueKey();

        IssueOutcome getOutcome();

        Instant getCountdownFrom();
    }

    interface RunningCountdown {
        UUID getId();

        String getCountdownState();

        Instant getCountdownFrom();

        Instant getCountdownDueAt();
    }

    /** First page of pending countdowns waiting to be started once AutoClose is enabled (AC-018.3). */
    @Query("""
            select r.id as id,
                   r.projectId as projectId,
                   r.jiraIssueKey as jiraIssueKey,
                   r.outcome as outcome,
                   r.countdownFrom as countdownFrom
              from SuggestionResult r
             where r.countdownState = 'PENDING'
             order by r.id asc
            """)
    List<PendingCountdown> findPendingCountdowns(Pageable pageable);

    /** Subsequent pages of pending countdowns ordered by id so rows started mid-scan are never skipped (AC-018.3). */
    @Query("""
            select r.id as id,
                   r.projectId as projectId,
                   r.jiraIssueKey as jiraIssueKey,
                   r.outcome as outcome,
                   r.countdownFrom as countdownFrom
              from SuggestionResult r
             where r.countdownState = 'PENDING'
               and r.id > :afterId
             order by r.id asc
            """)
    List<PendingCountdown> findPendingCountdownsAfter(@Param("afterId") UUID afterId, Pageable pageable);

    /** Running countdowns whose due or start times shift when a pause clears (AC-018.6). */
    @Query("""
            select r.id as id,
                   r.countdownState as countdownState,
                   r.countdownFrom as countdownFrom,
                   r.countdownDueAt as countdownDueAt
              from SuggestionResult r
             where r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE')
             order by r.id asc
            """)
    List<RunningCountdown> findRunningCountdowns();

    /** Moves a PENDING countdown to REMINDER_DUE with its working-time due instant (AC-018.1, AC-018.3). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = 'REMINDER_DUE', r.countdownDueAt = :dueAt
             where r.id = :id and r.countdownState = 'PENDING'
            """)
    int startCountdown(@Param("id") UUID id, @Param("dueAt") Instant dueAt);

    /** Shifts a PENDING countdown's start reference after a pause clears (AC-018.6). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownFrom = :countdownFrom
             where r.id = :id and r.countdownState = 'PENDING'
            """)
    int shiftPendingFrom(@Param("id") UUID id, @Param("countdownFrom") Instant countdownFrom);

    /** Shifts a REMINDER_DUE or CLOSE_DUE countdown's due instant after a pause clears (AC-018.6). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownDueAt = :countdownDueAt
             where r.id = :id and r.countdownState in ('REMINDER_DUE', 'CLOSE_DUE')
            """)
    int shiftDueAt(@Param("id") UUID id, @Param("countdownDueAt") Instant countdownDueAt);

    /**
     * Due unclaimed rows ordered oldest due first, bounded by {@code pageable} (at most 50 per tick; edge row 86).
     */
    @Query("""
            select r from SuggestionResult r
             where r.countdownState in ('REMINDER_DUE', 'CLOSE_DUE')
               and r.countdownDueAt <= :now
               and (r.countdownClaimedUntil is null or r.countdownClaimedUntil < :now)
             order by r.countdownDueAt asc, r.id asc
            """)
    List<SuggestionResult> findDueCountdowns(@Param("now") Instant now, Pageable pageable);

    /**
     * Next page of due unclaimed rows ordered by {@code (countdownDueAt, id)}, so skipped rows never starve later
     * Projects (AC-018.1, edge row 86, BUG-457).
     */
    @Query("""
            select r from SuggestionResult r
             where r.countdownState in ('REMINDER_DUE', 'CLOSE_DUE')
               and r.countdownDueAt <= :now
               and (r.countdownClaimedUntil is null or r.countdownClaimedUntil < :now)
               and (r.countdownDueAt > :afterDueAt or (r.countdownDueAt = :afterDueAt and r.id > :afterId))
             order by r.countdownDueAt asc, r.id asc
            """)
    List<SuggestionResult> findDueCountdownsAfter(
            @Param("now") Instant now,
            @Param("afterDueAt") Instant afterDueAt,
            @Param("afterId") UUID afterId,
            Pageable pageable);

    /**
     * Conditionally claims a due row for one tick step so overlapping ticks never handle the same row and rows answered
     * or shifted since selection are skipped (edge row 86).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownClaimedUntil = :claimedUntil
             where r.id = :id
               and r.countdownState = :expectedState
               and r.reporterAnswer is null
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
               and r.countdownDueAt <= :now
               and (r.countdownClaimedUntil is null or r.countdownClaimedUntil < :now)
            """)
    int claimCountdown(
            @Param("id") UUID id,
            @Param("expectedState") String expectedState,
            @Param("now") Instant now,
            @Param("claimedUntil") Instant claimedUntil);

    /**
     * Issues still waiting for the Reporter whose Jira comments are due for a look, longest unread first. Independent of
     * automatic closing (AC-018.4): a countdown whose step came due after closing was switched off is still here.
     */
    @Query("""
            select r from SuggestionResult r
             where r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE')
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
               and (r.countdownClaimedUntil is null or r.countdownClaimedUntil < :now)
             order by r.countdownClaimedUntil asc nulls first, r.id asc
            """)
    List<SuggestionResult> findCommentChecks(@Param("now") Instant now, Pageable pageable);

    /** Claims a row of {@link #findCommentChecks}; {@code nextLookAt} also spaces the looks at one Issue. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownClaimedUntil = :nextLookAt
             where r.id = :id
               and r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE')
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
               and (r.countdownClaimedUntil is null or r.countdownClaimedUntil < :now)
            """)
    int claimCommentCheck(@Param("id") UUID id, @Param("now") Instant now, @Param("nextLookAt") Instant nextLookAt);

    /** Releases a row's claim without advancing its state or attempt count. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.countdownClaimedUntil = null where r.id = :id")
    int releaseClaim(@Param("id") UUID id);

    /**
     * Increments the retry attempt count and holds the row out of {@link #findDueCountdowns} until {@code retryAt}, so
     * failing rows cannot starve other Projects' countdowns (AC-018.1, AC-018.8 'after retries', BUG-457).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownAttempts = r.countdownAttempts + 1,
                   r.countdownClaimedUntil = :retryAt
             where r.id = :id
            """)
    int recordAttemptAndHoldUntil(@Param("id") UUID id, @Param("retryAt") Instant retryAt);

    /**
     * Records the reminder and advances a REMINDER_DUE countdown to CLOSE_DUE while the issue is still
     * WAITING_FOR_REPORTER, resetting the retry counter and releasing the claim (AC-018.1, AC-018.7).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.remindedAt = :remindedAt,
                   r.reminderCommentId = :reminderCommentId,
                   r.countdownState = 'CLOSE_DUE',
                   r.countdownDueAt = :closeDueAt,
                   r.countdownAttempts = 0,
                   r.countdownClaimedUntil = null
             where r.id = :id
               and r.countdownState = 'REMINDER_DUE'
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
            """)
    int markReminded(
            @Param("id") UUID id,
            @Param("remindedAt") Instant remindedAt,
            @Param("reminderCommentId") String reminderCommentId,
            @Param("closeDueAt") Instant closeDueAt);

    /**
     * Marks an Issue solved automatically after the Reporter's Solved and the Done transition, only while it is still
     * {@code WAITING_FOR_REPORTER}, and finishes its countdown (AC-017.1).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.outcome = vn.tsolve.tracker.dto.IssueOutcome.SOLVED_AUTOMATICALLY,
                   r.closedAt = :closedAt,
                   r.countdownState = 'FINISHED',
                   r.countdownClaimedUntil = null
             where r.id = :id
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
            """)
    int markSolvedAutomatically(@Param("id") UUID id, @Param("closedAt") Instant closedAt);

    /** Stores the close time of an Issue solved by T-Solve that a person closed in Jira, once (AC-017.10). */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.closedAt = :closedAt
             where r.id = :id
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.SOLVED_AUTOMATICALLY
               and r.closedAt is null
            """)
    int markSolvedIssueClosed(@Param("id") UUID id, @Param("closedAt") Instant closedAt);

    /**
     * Marks an Issue closed for no response only while its outcome is still {@code WAITING_FOR_REPORTER}, so a
     * concurrent Reporter answer (e.g. {@code SOLVED_AUTOMATICALLY}) is never overwritten (AC-018.2, edge row 93).
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.outcome = vn.tsolve.tracker.dto.IssueOutcome.CLOSED_NO_RESPONSE,
                   r.closedAt = :closedAt,
                   r.countdownState = 'FINISHED',
                   r.countdownClaimedUntil = null
             where r.id = :id
               and r.outcome = vn.tsolve.tracker.dto.IssueOutcome.WAITING_FOR_REPORTER
               and r.reporterAnswer is null
            """)
    int markClosedNoResponse(@Param("id") UUID id, @Param("closedAt") Instant closedAt);
}
