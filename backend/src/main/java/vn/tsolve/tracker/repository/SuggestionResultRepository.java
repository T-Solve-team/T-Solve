package vn.tsolve.tracker.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.entity.SuggestionResult;

public interface SuggestionResultRepository extends JpaRepository<SuggestionResult, UUID> {

    Optional<SuggestionResult> findByJiraIssueKey(String jiraIssueKey);

    /**
     * Stores the suggestion only while the issue has none, so a retried or parallel job never overwrites one
     * (AC-011.7). Returns the number of rows changed: 0 when the row is gone or already filled.
     */
    @Transactional
    @Modifying
    @Query("""
            update SuggestionResult r
               set r.sourcesUsed = :sourcesUsed, r.suggestedSolution = :suggestedSolution
             where r.jiraIssueKey = :jiraIssueKey and r.suggestedSolution is null
            """)
    int fillSuggestion(
            @Param("jiraIssueKey") String jiraIssueKey,
            @Param("sourcesUsed") String sourcesUsed,
            @Param("suggestedSolution") String suggestedSolution);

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

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.outcome = :outcome where r.id = :id")
    int updateOutcome(@Param("id") UUID id, @Param("outcome") IssueOutcome outcome);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.outcome = :outcome where r.id = :id and r.outcome = :expected")
    int updateOutcomeIf(
            @Param("id") UUID id, @Param("expected") IssueOutcome expected, @Param("outcome") IssueOutcome outcome);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update SuggestionResult r set r.resolverId = :resolverId where r.id = :id")
    int updateResolver(@Param("id") UUID id, @Param("resolverId") UUID resolverId);

    /** Sets the countdown to PENDING from the Automatic comment time only when no countdown has started yet. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = 'PENDING', r.countdownFrom = :countdownFrom
             where r.id = :id and r.countdownState is null
            """)
    int markCountdownPending(@Param("id") UUID id, @Param("countdownFrom") Instant countdownFrom);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = :nextState, r.countdownDueAt = :dueAt
             where r.id = :id and r.countdownState = :expectedState
            """)
    int transitionCountdown(
            @Param("id") UUID id,
            @Param("expectedState") String expectedState,
            @Param("nextState") String nextState,
            @Param("dueAt") Instant dueAt);

    /** Stops a running countdown (PENDING, REMINDER_DUE or CLOSE_DUE) when the outcome leaves WAITING_FOR_REPORTER. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update SuggestionResult r
               set r.countdownState = 'STOPPED', r.countdownClaimedUntil = null
             where r.id = :id and r.countdownState in ('PENDING', 'REMINDER_DUE', 'CLOSE_DUE')
            """)
    int stopRunningCountdown(@Param("id") UUID id);
}
