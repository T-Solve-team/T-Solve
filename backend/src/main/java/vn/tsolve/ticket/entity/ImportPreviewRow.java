package vn.tsolve.ticket.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import vn.tsolve.ticket.csv.CsvRowValidator;
import vn.tsolve.ticket.csv.RowError;
import vn.tsolve.ticket.dto.AiFinding;

/** One data row of an uploaded file, with its raw values as read; length limits apply only to Ticket. */
@Entity
@Table(name = "import_preview_row")
public class ImportPreviewRow {

    @Embeddable
    public record Id(
            @Column(name = "preview_id") Long previewId,
            @Column(name = "row_no") int rowNo) {}

    @EmbeddedId
    private Id id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PreviewRowStatus status;

    @Column(name = "ticket_id", columnDefinition = "text")
    private String ticketId;

    @Column(columnDefinition = "text")
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(updatable = false, columnDefinition = "text")
    private String author;

    @Column(name = "resolved_date", columnDefinition = "text")
    private String resolvedDate;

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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<RowError> errors;

    @Column(name = "source_url", updatable = false, columnDefinition = "text")
    private String sourceUrl;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private List<IssueComment> comments = List.of();

    @Column(name = "has_security_level", nullable = false)
    private boolean hasSecurityLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_fill_status")
    private AiFillRowStatus aiFillStatus;

    @Column(name = "ai_drafted", nullable = false)
    private boolean aiDrafted;

    @Column(nullable = false)
    private boolean opened;

    @Column(name = "ai_checked")
    private Boolean aiChecked;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ai_findings", nullable = false, columnDefinition = "jsonb")
    private List<AiFinding> aiFindings = List.of();

    protected ImportPreviewRow() {}

    public ImportPreviewRow(Long previewId, int rowNo, Values values, List<RowError> errors, ImportType importType) {
        this.id = new Id(previewId, rowNo);
        this.status = initialStatus(errors, importType);
        this.ticketId = values.ticketId();
        this.title = values.title();
        this.description = values.description();
        this.author = values.author();
        this.resolvedDate = values.resolvedDate();
        this.symptoms = values.symptoms();
        this.rootCause = values.rootCause();
        this.resolutionSteps = values.resolutionSteps();
        this.workaround = values.workaround();
        this.scope = values.scope();
        this.errors = List.copyOf(errors);
    }

    /** One pulled Jira issue: the snapshot of AC-001.2, Needs Solution until its Solution is written. */
    public static ImportPreviewRow jiraIssue(
            Long previewId, int rowNo, Values values, String sourceUrl, List<IssueComment> comments) {
        return jiraIssue(previewId, rowNo, values, sourceUrl, comments, false);
    }

    /** One pulled Jira issue, including whether Jira reported a security level (AC-001.2, AC-011.2). */
    public static ImportPreviewRow jiraIssue(
            Long previewId,
            int rowNo,
            Values values,
            String sourceUrl,
            List<IssueComment> comments,
            boolean hasSecurityLevel) {
        ImportPreviewRow row = new ImportPreviewRow(previewId, rowNo, values, List.of(), ImportType.WITHOUT_SOLUTION);
        row.sourceUrl = sourceUrl;
        row.comments = List.copyOf(comments);
        row.hasSecurityLevel = hasSecurityLevel;
        return row;
    }

    /** The one row of a Manual Draft (D14): the fields as typed, not validated. */
    public static ImportPreviewRow manualDraft(Long previewId, Values values) {
        return new ImportPreviewRow(previewId, 1, values, List.of(), ImportType.WITH_SOLUTION);
    }

    /** Save as draft again on a Manual Draft (AC-006.10): every field is replaced by what is typed now. */
    public void rewrite(Values values) {
        this.ticketId = values.ticketId();
        this.title = values.title();
        this.description = values.description();
        this.resolvedDate = values.resolvedDate();
        this.symptoms = values.symptoms();
        this.rootCause = values.rootCause();
        this.resolutionSteps = values.resolutionSteps();
        this.workaround = values.workaround();
        this.scope = values.scope();
    }

    private static PreviewRowStatus initialStatus(List<RowError> errors, ImportType importType) {
        if (!errors.isEmpty()) {
            return PreviewRowStatus.ERROR;
        }
        return importType == ImportType.WITHOUT_SOLUTION ? PreviewRowStatus.NEEDS_SOLUTION : PreviewRowStatus.VALID;
    }

    /** The template columns of one row, as written in the file (null when the cell is missing). */
    public record Values(
            String ticketId,
            String title,
            String description,
            String author,
            String resolvedDate,
            String symptoms,
            String rootCause,
            String resolutionSteps,
            String workaround,
            String scope) {}

    /** Stores the Solution written on the preview, replacing any earlier one; the row becomes Valid (AC-013.1). */
    public void fillSolution(
            String symptoms, String rootCause, String resolutionSteps, String workaround, String scope) {
        this.symptoms = symptoms;
        this.rootCause = rootCause;
        this.resolutionSteps = resolutionSteps;
        this.workaround = workaround;
        this.scope = scope;
        this.status = PreviewRowStatus.VALID;
        // after a save the text is the Project Manager's (AC-018.12); a Drafting mark goes too, so the running job
        // discards its draft (AC-018.7) and the row shows no "Drafting…" tag
        clearAiMarks();
    }

    /** The five Solution sections of an AI draft, as {@code ai} returned them. */
    public record Sections(
            String symptoms, String rootCause, String resolutionSteps, String workaround, String scope) {}

    /** A row the next AI fill run would mark: Needs Solution, neither Drafting nor AI drafted (AC-018.1). */
    public boolean isAiFillEligible() {
        return status == PreviewRowStatus.NEEDS_SOLUTION && aiFillStatus != AiFillRowStatus.DRAFTING && !aiDrafted;
    }

    /** Still waiting for its draft: the job stores a draft only on such a row (AC-018.5, AC-018.7). */
    public boolean isDrafting() {
        return status == PreviewRowStatus.NEEDS_SOLUTION && aiFillStatus == AiFillRowStatus.DRAFTING;
    }

    public void markDrafting() {
        aiFillStatus = AiFillRowStatus.DRAFTING;
    }

    /**
     * Stores a {@code DRAFTED} result (AC-018.5): trimmed sections, an empty one as null; Valid only with Root cause
     * and Resolution steps within the Solution limit, otherwise still Needs Solution with the sections kept.
     */
    public void storeAiDraft(Sections draft, List<AiFinding> findings, boolean checked) {
        this.symptoms = trimToNull(draft.symptoms());
        this.rootCause = trimToNull(draft.rootCause());
        this.resolutionSteps = trimToNull(draft.resolutionSteps());
        this.workaround = trimToNull(draft.workaround());
        this.scope = trimToNull(draft.scope());
        this.aiFillStatus = null;
        this.aiDrafted = true;
        this.opened = false;
        this.aiFindings = List.copyOf(findings);
        this.aiChecked = checked;
        if (rootCause != null && resolutionSteps != null && solutionLength() <= CsvRowValidator.SOLUTION_MAX_LENGTH) {
            this.status = PreviewRowStatus.VALID;
        }
    }

    /** "AI could not draft" (AC-018.6): the row stays Needs Solution with no Solution. */
    public void markAiFailed() {
        aiFillStatus = AiFillRowStatus.FAILED;
    }

    /** Stop, or the end of a run with rows left (AC-018.8, AC-018.10). */
    public void clearDrafting() {
        if (aiFillStatus == AiFillRowStatus.DRAFTING) {
            aiFillStatus = null;
        }
    }

    /** Opening the row's popup (AC-018.13); only an AI-drafted row records it. */
    public void markOpened() {
        if (aiDrafted) {
            opened = true;
        }
    }

    private void clearAiMarks() {
        aiFillStatus = null;
        aiDrafted = false;
        aiFindings = List.of();
        aiChecked = null;
    }

    private int solutionLength() {
        return Stream.of(symptoms, rootCause, resolutionSteps, workaround, scope)
                .filter(Objects::nonNull)
                .mapToInt(s -> s.codePointCount(0, s.length()))
                .sum();
    }

    private static String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Removing applies to Valid and Error rows alike (AC-003.1). */
    public void remove() {
        status = PreviewRowStatus.REMOVED;
    }

    public Id getId() {
        return id;
    }

    public int getRowNo() {
        return id.rowNo();
    }

    public PreviewRowStatus getStatus() {
        return status;
    }

    public Values getValues() {
        return new Values(
                ticketId,
                title,
                description,
                author,
                resolvedDate,
                symptoms,
                rootCause,
                resolutionSteps,
                workaround,
                scope);
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public List<IssueComment> getComments() {
        return comments;
    }

    public List<RowError> getErrors() {
        return errors;
    }

    public boolean hasSecurityLevel() {
        return hasSecurityLevel;
    }

    public AiFillRowStatus getAiFillStatus() {
        return aiFillStatus;
    }

    public boolean isAiDrafted() {
        return aiDrafted;
    }

    public boolean isOpened() {
        return opened;
    }

    public Boolean getAiChecked() {
        return aiChecked;
    }

    public List<AiFinding> getAiFindings() {
        return aiFindings;
    }
}
