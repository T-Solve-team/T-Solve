package vn.tsolve.knowledgegap.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

/** Native pgvector and advisory-lock SQL for Knowledge gap topic grouping (STORY-002). */
public interface GapGroupingRepository extends Repository<KnowledgeGapTopic, UUID> {

    /**
     * Acquires the per-Workspace transaction-scoped advisory lock, released automatically on commit or rollback
     * (AC-002.7). Selected via {@code FROM} to avoid returning PostgreSQL's {@code void} type through JDBC.
     */
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(CAST(:lockKey AS bigint))", nativeQuery = true)
    Integer acquireGroupingLock(@Param("lockKey") long lockKey);

    /**
     * Finds the topic with the highest cosine similarity to the signal's stored vector within the same Department
     * (or No Department when null), across open and closed topics alike; ties break by earliest {@code created_at}
     * (AC-002.1, AC-002.4).
     */
    @Query(value = """
            SELECT t.knowledge_gap_topic_id AS "topicId",
                   1 - (t.centre <=> s.vector) AS similarity
            FROM knowledge_gap_topic t
            JOIN knowledge_gap_signal s ON s.knowledge_gap_signal_id = :signalId
            WHERE t.department_id IS NOT DISTINCT FROM s.department_id
            ORDER BY t.centre <=> s.vector, t.created_at, t.knowledge_gap_topic_id
            LIMIT 1
            """, nativeQuery = true)
    Optional<NearestTopic> findNearestTopic(@Param("signalId") UUID signalId);

    /**
     * Creates a new open topic from the signal's Department, vector and occurrence time without loading the vector
     * into Java (AC-002.3).
     */
    @Query(value = """
            INSERT INTO knowledge_gap_topic (
                department_id, title, centre, status, signal_count, last_signal_at, created_at)
            SELECT s.department_id, :title, s.vector, 'OPEN', 1, s.occurred_at, :createdAt
            FROM knowledge_gap_signal s
            WHERE s.knowledge_gap_signal_id = :signalId
            RETURNING knowledge_gap_topic_id
            """, nativeQuery = true)
    UUID createTopicFromSignal(
            @Param("signalId") UUID signalId, @Param("title") String title, @Param("createdAt") Instant createdAt);

    /** Links an ungrouped signal to its topic (AC-002.2, AC-002.3). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE knowledge_gap_signal
            SET topic_id = :topicId
            WHERE knowledge_gap_signal_id = :signalId AND topic_id IS NULL
            """, nativeQuery = true)
    int assignSignalToTopic(@Param("signalId") UUID signalId, @Param("topicId") UUID topicId);

    /**
     * Updates a topic's signal count, latest signal time and mean centre after a signal joins it (AC-002.2, Edge 13).
     * Acquires PostgreSQL's row lock on the topic row so concurrent REST commands serialize against grouping.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE knowledge_gap_topic
            SET signal_count = signal_count + 1,
                last_signal_at = GREATEST(last_signal_at, :occurredAt),
                centre = (SELECT avg(vector) FROM knowledge_gap_signal WHERE topic_id = :topicId)
            WHERE knowledge_gap_topic_id = :topicId
            """, nativeQuery = true)
    int updateTopicAfterJoin(@Param("topicId") UUID topicId, @Param("occurredAt") Instant occurredAt);

    /**
     * Reads the occurrence times of the newest grouped signals strictly after the topic's closing time, newest first,
     * for the reopen rule (AC-006.1, AC-006.4).
     */
    @Query("""
            select s.occurredAt
            from KnowledgeGapSignal s
            where s.topicId = :topicId
              and s.occurredAt > :closedAt
            order by s.occurredAt desc, s.id desc
            """)
    List<Instant> findRecentSignalTimesAfterClose(
            @Param("topicId") UUID topicId, @Param("closedAt") Instant closedAt, Pageable pageable);

    /**
     * Counts grouped signals whose occurrence time is strictly after the topic's closing time, used for the reopen
     * notification text (AC-006.2).
     */
    @Query("""
            select count(s.id)
            from KnowledgeGapSignal s
            where s.topicId = :topicId
              and s.occurredAt > :closedAt
            """)
    long countSignalsAfterClose(@Param("topicId") UUID topicId, @Param("closedAt") Instant closedAt);

    interface NearestTopic {
        UUID getTopicId();

        double getSimilarity();
    }
}
