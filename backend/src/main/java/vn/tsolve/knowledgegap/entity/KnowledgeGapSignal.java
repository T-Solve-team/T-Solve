package vn.tsolve.knowledgegap.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Read-only signal row written by native SQL; {@code vector} and {@code source_group} are unmapped. */
@Entity
@Table(name = "knowledge_gap_signal")
public class KnowledgeGapSignal {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "knowledge_gap_signal_id")
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 20, updatable = false)
    private GapSignalKind kind;

    @Column(name = "source_ref", nullable = false, updatable = false, columnDefinition = "text")
    private String sourceRef;

    @Column(name = "department_id", updatable = false)
    private UUID departmentId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Column(name = "text", nullable = false, updatable = false, columnDefinition = "text")
    private String text;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(name = "topic_id", updatable = false)
    private UUID topicId;

    protected KnowledgeGapSignal() {}

    public UUID getId() {
        return id;
    }

    public GapSignalKind getKind() {
        return kind;
    }

    public String getSourceRef() {
        return sourceRef;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getText() {
        return text;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public UUID getTopicId() {
        return topicId;
    }
}
