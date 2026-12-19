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
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import vn.tsolve.common.exception.BusinessRuleException;

/** A resolved issue with its Solution (GBR-33). projectId points at the workspace module's Project. */
// A write holds only the changed columns, so a request that loaded the row earlier cannot put back an old
// solution_scope over the correction's PROJECT (AC-011.8, BUG-528).
@Entity
@Table(name = "ticket")
@DynamicUpdate
public class Ticket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "ticket_id")
    private UUID id;

    @Column(name = "public_id", insertable = false, updatable = false)
    private UUID publicId;

    @Column(name = "source_ticket_id", nullable = false, updatable = false)
    private String ticketId;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TicketSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TicketStatus status;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    private String writer;

    @Column(name = "resolved_date")
    private LocalDate resolvedDate;

    @Column(name = "source_link", length = 500, updatable = false)
    private String sourceLink;

    @Column(columnDefinition = "text")
    private String symptoms;

    @Column(name = "root_cause", columnDefinition = "text")
    private String rootCause;

    @Column(name = "resolution_steps", columnDefinition = "text")
    private String resolutionSteps;

    @Column(columnDefinition = "text")
    private String workaround;

    @Column(columnDefinition = "text")
    private String scope;

    @Column(name = "import_batch_id", updatable = false)
    private Long importBatchId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", insertable = false)
    private Instant updatedAt;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    @Column(name = "change_request_comment", columnDefinition = "text")
    private String changeRequestComment;

    @Column(name = "writer_id", updatable = false)
    private UUID writerId;

    @Column(name = "review_due_date", insertable = false, updatable = false)
    private LocalDate reviewDueDate;

    @Column(name = "review_queue_entered_at", insertable = false, updatable = false)
    private Instant reviewQueueEnteredAt;

    @Column(name = "expired_at", insertable = false, updatable = false)
    private Instant expiredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_before_expiry", insertable = false, updatable = false)
    private TicketStatus statusBeforeExpiry;

    @Enumerated(EnumType.STRING)
    @Column(name = "solution_scope", nullable = false, length = 20)
    private SolutionScope solutionScope = SolutionScope.DEPARTMENT;

    @Column(nullable = false)
    private int version = 1;

    @Column(name = "replaces_ticket_id", updatable = false)
    private UUID replacesTicketId;

    @Column(name = "update_assignee_id")
    private UUID updateAssigneeId;

    protected Ticket() {}

    /** An imported ticket: brought in by its Project Manager, so it is Published at once (GBR-23). */
    public static Ticket imported(
            String ticketId,
            UUID projectId,
            TicketSource source,
            Long importBatchId,
            String title,
            String description,
            String writer,
            LocalDate resolvedDate,
            Solution solution) {
        return imported(
                ticketId, projectId, source, importBatchId, title, description, writer, resolvedDate, null, solution);
    }

    public static Ticket imported(
            String ticketId,
            UUID projectId,
            TicketSource source,
            Long importBatchId,
            String title,
            String description,
            String writer,
            LocalDate resolvedDate,
            String sourceLink,
            Solution solution) {
        return imported(
                ticketId,
                projectId,
                source,
                importBatchId,
                title,
                description,
                writer,
                resolvedDate,
                sourceLink,
                SolutionScope.DEPARTMENT,
                solution);
    }

    public static Ticket imported(
            String ticketId,
            UUID projectId,
            TicketSource source,
            Long importBatchId,
            String title,
            String description,
            String writer,
            LocalDate resolvedDate,
            String sourceLink,
            SolutionScope solutionScope,
            Solution solution) {
        Ticket t = new Ticket();
        t.ticketId = ticketId;
        t.projectId = projectId;
        t.source = source;
        t.status = TicketStatus.PUBLISHED;
        t.importBatchId = importBatchId;
        t.title = title;
        t.description = description;
        t.writer = writer;
        t.resolvedDate = resolvedDate;
        t.sourceLink = sourceLink;
        t.solutionScope = solutionScope == null ? SolutionScope.DEPARTMENT : solutionScope;
        t.symptoms = solution.symptoms();
        t.rootCause = solution.rootCause();
        t.resolutionSteps = solution.resolutionSteps();
        t.workaround = solution.workaround();
        t.scope = solution.scope();
        return t;
    }

    /** A ticket entered by hand by its Project Manager (UC-22): Published at once; they are its writer (D15). */
    public static Ticket manual(
            String ticketId,
            UUID projectId,
            Long importBatchId,
            String title,
            String description,
            String writer,
            UUID writerId,
            LocalDate resolvedDate,
            Solution solution) {
        Ticket t = imported(
                ticketId,
                projectId,
                TicketSource.MANUAL,
                importBatchId,
                title,
                description,
                writer,
                resolvedDate,
                solution);
        t.writerId = writerId;
        return t;
    }

    /**
     * The Draft of the next version of {@code old} (STORY-013, D48): same Project, Ticket ID, title, description,
     * resolved date, source link, Solution scope and five sections; the caller is its writer. Not Evidence, decisions,
     * feedback, use count or review due date.
     */
    public static Ticket newVersion(Ticket old, UUID writerId, String writerName, int version) {
        Ticket t = new Ticket();
        t.ticketId = old.ticketId;
        t.projectId = old.projectId;
        t.source = TicketSource.UPDATE;
        t.status = TicketStatus.DRAFT;
        t.title = old.title;
        t.description = old.description;
        t.writer = writerName;
        t.writerId = writerId;
        t.resolvedDate = old.resolvedDate;
        t.sourceLink = old.sourceLink;
        t.solutionScope = old.solutionScope;
        t.symptoms = old.symptoms;
        t.rootCause = old.rootCause;
        t.resolutionSteps = old.resolutionSteps;
        t.workaround = old.workaround;
        t.scope = old.scope;
        t.version = version;
        t.replacesTicketId = old.id;
        return t;
    }

    /**
     * A new version its writer may still save and submit: source Update, in Draft or sent back by Request Changes
     * (ticket-repository D58).
     */
    public boolean isEditableNewVersion() {
        return source == TicketSource.UPDATE
                && replacesTicketId != null
                && (status == TicketStatus.DRAFT || status == TicketStatus.CHANGES_REQUESTED);
    }

    /**
     * Stores what the writer typed in an editable new version without checking required sections and keeps its
     * status (AC-013.5); empty text is null.
     */
    public void editDraft(String newTitle, String newDescription, LocalDate newResolvedDate, Solution solution) {
        if (!isEditableNewVersion()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        if (newTitle != null && !newTitle.isBlank()) {
            title = newTitle.strip();
        }
        description = blankToNull(newDescription);
        resolvedDate = newResolvedDate;
        symptoms = blankToNull(solution.symptoms());
        rootCause = blankToNull(solution.rootCause());
        resolutionSteps = blankToNull(solution.resolutionSteps());
        workaround = blankToNull(solution.workaround());
        scope = blankToNull(solution.scope());
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** The five Solution sections (GBR-33); Symptoms, Workaround and Scope are optional, null when empty (KAN-474). */
    public record Solution(
            String symptoms, String rootCause, String resolutionSteps, String workaround, String scope) {}

    /**
     * Widens this ticket's Solution scope to the whole company (STORY-011, D52). A PROJECT-scope ticket comes from a
     * Jira issue with a security level and can never be widened (AC-011.4).
     */
    public void widenScope() {
        if (solutionScope == SolutionScope.PROJECT) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        solutionScope = SolutionScope.COMPANY;
    }

    /** Assigns an account to update this Ticket while it is in Needs update (STORY-018, AC-018.2). */
    public void assignUpdate(UUID assigneeId, Instant at) {
        if (status != TicketStatus.NEEDS_UPDATE) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        updateAssigneeId = assigneeId;
        updatedAt = at;
    }

    /** Changes the status, only as {@link TicketStatus#canMoveTo} allows (STORY-005); otherwise MSG06. */
    public void moveTo(TicketStatus to, Instant at) {
        if (!status.canMoveTo(to)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        status = to;
        updatedAt = at;
    }

    /**
     * Keeps the reviewer's feedback of the decision that moved this ticket to {@code outcome}. Only after
     * {@link #moveTo} reached {@code outcome}, so a reason never sits on a ticket in another status.
     */
    public void recordReviewFeedback(TicketStatus outcome, String feedback) {
        if (status != outcome) {
            throw new IllegalStateException("Feedback for " + outcome + " on a ticket that is " + status);
        }
        rejectionReason = outcome == TicketStatus.REJECTED ? feedback : null;
        changeRequestComment = outcome == TicketStatus.CHANGES_REQUESTED ? feedback : null;
    }

    public UUID getId() {
        return id;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getTicketId() {
        return ticketId;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public TicketSource getSource() {
        return source;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public String getWriter() {
        return writer;
    }

    public UUID getWriterId() {
        return writerId;
    }

    public LocalDate getReviewDueDate() {
        return reviewDueDate;
    }

    public Instant getExpiredAt() {
        return expiredAt;
    }

    public TicketStatus getStatusBeforeExpiry() {
        return statusBeforeExpiry;
    }

    public String getChangeRequestComment() {
        return changeRequestComment;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public LocalDate getResolvedDate() {
        return resolvedDate;
    }

    public String getSourceLink() {
        return sourceLink;
    }

    public Solution getSolution() {
        return new Solution(symptoms, rootCause, resolutionSteps, workaround, scope);
    }

    public Long getImportBatchId() {
        return importBatchId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public SolutionScope getSolutionScope() {
        return solutionScope;
    }

    public int getVersion() {
        return version;
    }

    public UUID getReplacesTicketId() {
        return replacesTicketId;
    }

    public UUID getUpdateAssigneeId() {
        return updateAssigneeId;
    }
}
