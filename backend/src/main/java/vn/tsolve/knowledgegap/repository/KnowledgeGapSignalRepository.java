package vn.tsolve.knowledgegap.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;

public interface KnowledgeGapSignalRepository extends JpaRepository<KnowledgeGapSignal, UUID> {

    /**
     * Inserts a new signal row or returns empty when a signal of the same source group and reference already exists
     * (AC-001.5). Native SQL is required for the pgvector column and {@code ON CONFLICT ... RETURNING}.
     */
    @Query(value = """
            INSERT INTO knowledge_gap_signal (
                kind, source_ref, department_id, project_id, text, vector, occurred_at, received_at)
            VALUES (
                :kind, :sourceRef, CAST(:departmentId AS uuid), CAST(:projectId AS uuid),
                :text, CAST(:vector AS vector), :occurredAt, :receivedAt)
            ON CONFLICT ON CONSTRAINT uq_knowledge_gap_signal_source DO NOTHING
            RETURNING knowledge_gap_signal_id
            """, nativeQuery = true)
    Optional<UUID> insertIfAbsent(
            @Param("kind") String kind,
            @Param("sourceRef") String sourceRef,
            @Param("departmentId") UUID departmentId,
            @Param("projectId") UUID projectId,
            @Param("text") String text,
            @Param("vector") String vectorLiteral,
            @Param("occurredAt") Instant occurredAt,
            @Param("receivedAt") Instant receivedAt);

    List<KnowledgeGapSignal> findTop5ByTopicIdOrderByOccurredAtDescIdDesc(UUID topicId);
}
