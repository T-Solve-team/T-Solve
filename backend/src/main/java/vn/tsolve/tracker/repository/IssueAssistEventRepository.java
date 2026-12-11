package vn.tsolve.tracker.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.entity.IssueAssistEvent;

public interface IssueAssistEventRepository extends JpaRepository<IssueAssistEvent, UUID> {

    /** Oldest first (newest last), stable on equal timestamps via the UUID primary key (AC-021.6). */
    List<IssueAssistEvent> findBySuggestionIdOrderByOccurredAtAscIdAsc(UUID suggestionId);

    /**
     * Inserts one timeline event, skipping on conflict against {@code uq_issue_assist_event_dedupe} so retries record
     * once (edge row 69). Returns 1 when inserted, 0 when deduplicated.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    INSERT INTO issue_assist_event (
                        suggestion_id, event_type, occurred_at, actor_type,
                        actor_account_id, resolver_id, previous_resolver_id,
                        reason, text, dedupe_key
                    ) VALUES (
                        :suggestionId, :eventType, :occurredAt, :actorType,
                        :actorAccountId, :resolverId, :previousResolverId,
                        :reason, :text, :dedupeKey
                    )
                    ON CONFLICT (suggestion_id, dedupe_key) WHERE dedupe_key IS NOT NULL DO NOTHING
                    """, nativeQuery = true)
    int insertIfAbsent(
            @Param("suggestionId") UUID suggestionId,
            @Param("eventType") String eventType,
            @Param("occurredAt") Instant occurredAt,
            @Param("actorType") String actorType,
            @Param("actorAccountId") UUID actorAccountId,
            @Param("resolverId") UUID resolverId,
            @Param("previousResolverId") UUID previousResolverId,
            @Param("reason") String reason,
            @Param("text") String text,
            @Param("dedupeKey") String dedupeKey);
}
