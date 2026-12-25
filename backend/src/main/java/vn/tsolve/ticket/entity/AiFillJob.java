package vn.tsolve.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * The background job of one AI fill run that has not ended yet (AC-018.17). It outlives its run and even the preview:
 * a stopped job still drafts its current row and holds its worker thread.
 */
@Entity
@Table(name = "ai_fill_job")
public class AiFillJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "ai_fill_job_id")
    private UUID id;

    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    /** The last progress; the start until a row has a result (AC-018.18). */
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AiFillJob() {}

    public AiFillJob(UUID runId, Instant startedAt) {
        this.runId = runId;
        this.updatedAt = startedAt;
    }

    public UUID getRunId() {
        return runId;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
