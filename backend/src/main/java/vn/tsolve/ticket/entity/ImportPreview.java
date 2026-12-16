package vn.tsolve.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * An uploaded file or a Jira pull waiting for Confirm. Each Project Manager has at most one that is not a Draft
 * (partial unique index on owner); Drafts are kept until finished or deleted (GBR-26).
 */
// Save as draft writes without the preview lock; writing every column would undo a concurrent AI fill step (BUG-490)
@DynamicUpdate
@Entity
@Table(name = "import_preview")
public class ImportPreview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private String owner;

    // updatable only for a Manual Draft, whose Project the user may change (moveManualDraft)
    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TicketSource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "import_type", nullable = false, updatable = false)
    private ImportType importType;

    @Column(name = "file_name", updatable = false)
    private String fileName;

    @Column(name = "resolved_from", updatable = false)
    private LocalDate resolvedFrom;

    @Column(name = "resolved_to", updatable = false)
    private LocalDate resolvedTo;

    @Column(name = "more_available", nullable = false, updatable = false)
    private boolean moreAvailable;

    @Column(name = "draft_saved_at")
    private Instant draftSavedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_fill_status")
    private AiFillStatus aiFillStatus;

    @Column(name = "ai_fill_done", nullable = false)
    private int aiFillDone;

    @Column(name = "ai_fill_total", nullable = false)
    private int aiFillTotal;

    // the worker job's record id: a job of an earlier run sees it is stale (design "Change 2026-12-12")
    @Column(name = "ai_fill_run_id")
    private UUID aiFillRunId;

    // null until the job picks the run up; then the time of its last progress
    @Column(name = "ai_fill_updated_at")
    private Instant aiFillUpdatedAt;

    protected ImportPreview() {}

    public ImportPreview(
            String owner,
            UUID projectId,
            TicketSource source,
            ImportType importType,
            String fileName,
            Instant createdAt) {
        this.owner = owner;
        this.projectId = projectId;
        this.source = source;
        this.importType = importType;
        this.fileName = fileName;
        this.createdAt = createdAt;
    }

    /**
     * A Jira pull: no file, and no Solutions, so it is handled like a {@code WITHOUT_SOLUTION} file; moreAvailable =
     * more issues match the range than were kept (MSG35).
     */
    public static ImportPreview jira(
            String owner, UUID projectId, LocalDate from, LocalDate to, boolean moreAvailable, Instant createdAt) {
        ImportPreview preview = new ImportPreview(
                owner, projectId, TicketSource.JIRA_IMPORT, ImportType.WITHOUT_SOLUTION, null, createdAt);
        preview.resolvedFrom = from;
        preview.resolvedTo = to;
        preview.moreAvailable = moreAvailable;
        return preview;
    }

    /** A manual entry saved as a Draft (D14): its one row holds the fields as typed, so it counts as with Solution. */
    public static ImportPreview manualDraft(String owner, UUID projectId, Instant savedAt) {
        ImportPreview preview =
                new ImportPreview(owner, projectId, TicketSource.MANUAL, ImportType.WITH_SOLUTION, null, savedAt);
        preview.draftSavedAt = savedAt;
        return preview;
    }

    /** Save as draft again on a Manual Draft (AC-006.10): the Project chosen now and the new save time. */
    public void moveManualDraft(UUID projectId, Instant savedAt) {
        if (source != TicketSource.MANUAL) {
            throw new IllegalStateException("Only a Manual Draft changes its Project");
        }
        this.projectId = projectId;
        this.draftSavedAt = savedAt;
    }

    /** Marks the preview a Draft, or moves the save time of a Draft saved before (AC-004.1, AC-004.7). */
    public void saveAsDraft(Instant savedAt) {
        draftSavedAt = savedAt;
    }

    /** A new AI fill run over {@code total} Drafting rows (AC-018.1); replaces any earlier run. */
    public void startAiFill(UUID runId, int total) {
        this.aiFillStatus = AiFillStatus.RUNNING;
        this.aiFillDone = 0;
        this.aiFillTotal = total;
        this.aiFillRunId = runId;
        this.aiFillUpdatedAt = null;
    }

    /** The job took the run; a second delivery of the same run finds this time set (AC-018.10). */
    public void aiFillPickedUp(Instant now) {
        this.aiFillUpdatedAt = now;
    }

    /** One row of the run has a result (AC-018.5, AC-018.6). */
    public void aiFillRowDone(Instant now) {
        this.aiFillDone++;
        this.aiFillUpdatedAt = now;
    }

    /** The run ended: {@code DONE} or {@code STOPPED} (AC-018.8, AC-018.10). */
    public void finishAiFill(AiFillStatus status) {
        this.aiFillStatus = status;
    }

    public boolean isAiFillRun(UUID runId) {
        return runId != null && runId.equals(aiFillRunId);
    }

    public boolean isAiFillRunning() {
        return aiFillStatus == AiFillStatus.RUNNING;
    }

    public AiFillStatus getAiFillStatus() {
        return aiFillStatus;
    }

    public int getAiFillDone() {
        return aiFillDone;
    }

    public int getAiFillTotal() {
        return aiFillTotal;
    }

    public UUID getAiFillRunId() {
        return aiFillRunId;
    }

    public Instant getAiFillUpdatedAt() {
        return aiFillUpdatedAt;
    }

    public boolean isDraft() {
        return draftSavedAt != null;
    }

    public Long getId() {
        return id;
    }

    public String getOwner() {
        return owner;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public TicketSource getSource() {
        return source;
    }

    public ImportType getImportType() {
        return importType;
    }

    public String getFileName() {
        return fileName;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public LocalDate getResolvedFrom() {
        return resolvedFrom;
    }

    public LocalDate getResolvedTo() {
        return resolvedTo;
    }

    public boolean isMoreAvailable() {
        return moreAvailable;
    }

    public Instant getDraftSavedAt() {
        return draftSavedAt;
    }
}
