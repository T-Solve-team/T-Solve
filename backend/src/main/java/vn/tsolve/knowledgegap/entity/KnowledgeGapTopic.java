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
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** A grouped Knowledge gap topic. The {@code centre} vector is read and written only by native pgvector SQL. */
@Entity
@Table(name = "knowledge_gap_topic")
public class KnowledgeGapTopic {

    public static final int MAX_TITLE_LENGTH = 120;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "knowledge_gap_topic_id")
    private UUID id;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "title", nullable = false, length = 120)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private GapStatus status;

    @Column(name = "signal_count", nullable = false)
    private int signalCount;

    @Column(name = "last_signal_at", nullable = false)
    private Instant lastSignalAt;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "assigned_by")
    private UUID assignedBy;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "link_type", length = 10)
    private GapLinkType linkType;

    @Column(name = "link_id")
    private UUID linkId;

    @Column(name = "link_title", columnDefinition = "text")
    private String linkTitle;

    @Column(name = "reopened_at")
    private Instant reopenedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_link_type", length = 10)
    private GapLinkType previousLinkType;

    @Column(name = "previous_link_id")
    private UUID previousLinkId;

    @Column(name = "previous_link_title", columnDefinition = "text")
    private String previousLinkTitle;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected KnowledgeGapTopic() {}

    public void assign(UUID assigneeId, LocalDate dueDate, UUID assignedBy, Instant assignedAt) {
        if (status != GapStatus.OPEN) {
            throw new IllegalStateException("Cannot assign a closed topic");
        }
        this.assigneeId = Objects.requireNonNull(assigneeId, "assigneeId");
        this.dueDate = Objects.requireNonNull(dueDate, "dueDate");
        this.assignedBy = Objects.requireNonNull(assignedBy, "assignedBy");
        this.assignedAt = Objects.requireNonNull(assignedAt, "assignedAt");
    }

    public void rename(String title) {
        Objects.requireNonNull(title, "title");
        String trimmed = title.strip();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Title must not be blank");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException("Title must be at most " + MAX_TITLE_LENGTH + " characters");
        }
        this.title = trimmed;
    }

    public void close(GapLinkType linkType, UUID linkId, String linkTitle, UUID closedBy, Instant closedAt) {
        if (status != GapStatus.OPEN) {
            throw new IllegalStateException("Topic is already closed");
        }
        Objects.requireNonNull(linkType, "linkType");
        Objects.requireNonNull(linkId, "linkId");
        Objects.requireNonNull(linkTitle, "linkTitle");
        Objects.requireNonNull(closedBy, "closedBy");
        Objects.requireNonNull(closedAt, "closedAt");
        this.status = GapStatus.CLOSED;
        this.linkType = linkType;
        this.linkId = linkId;
        this.linkTitle = linkTitle;
        this.closedBy = closedBy;
        this.closedAt = closedAt;
    }

    public void reopen(Instant reopenedAt, boolean keepAssignee) {
        if (status != GapStatus.CLOSED) {
            throw new IllegalStateException("Topic is not closed");
        }
        Objects.requireNonNull(reopenedAt, "reopenedAt");
        this.status = GapStatus.OPEN;
        this.reopenedAt = reopenedAt;
        this.previousLinkType = this.linkType;
        this.previousLinkId = this.linkId;
        this.previousLinkTitle = this.linkTitle;
        this.linkType = null;
        this.linkId = null;
        this.linkTitle = null;
        this.closedAt = null;
        this.closedBy = null;
        this.dueDate = null;
        if (!keepAssignee) {
            this.assigneeId = null;
            this.assignedBy = null;
            this.assignedAt = null;
        }
    }

    public void moveAssignee(UUID newAssigneeId, Instant movedAt) {
        if (status != GapStatus.OPEN) {
            throw new IllegalStateException("Cannot move assignee on a closed topic");
        }
        this.assigneeId = Objects.requireNonNull(newAssigneeId, "newAssigneeId");
        this.assignedBy = null;
        this.assignedAt = Objects.requireNonNull(movedAt, "movedAt");
    }

    public UUID getId() {
        return id;
    }

    public UUID getDepartmentId() {
        return departmentId;
    }

    public String getTitle() {
        return title;
    }

    public GapStatus getStatus() {
        return status;
    }

    public int getSignalCount() {
        return signalCount;
    }

    public Instant getLastSignalAt() {
        return lastSignalAt;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public UUID getAssignedBy() {
        return assignedBy;
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedBy() {
        return closedBy;
    }

    public GapLinkType getLinkType() {
        return linkType;
    }

    public UUID getLinkId() {
        return linkId;
    }

    public String getLinkTitle() {
        return linkTitle;
    }

    public Instant getReopenedAt() {
        return reopenedAt;
    }

    public boolean isReopened() {
        return reopenedAt != null;
    }

    public GapLinkType getPreviousLinkType() {
        return previousLinkType;
    }

    public UUID getPreviousLinkId() {
        return previousLinkId;
    }

    public String getPreviousLinkTitle() {
        return previousLinkTitle;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
