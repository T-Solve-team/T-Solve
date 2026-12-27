package vn.tsolve.wiki.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The Confluence space a Wiki Space reads its pages from (STORY-009). The token is stored encrypted only. */
@Entity
@Table(name = "wiki_confluence_link")
public class SpaceConfluenceLink {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "wiki_confluence_link_id")
    private UUID id;

    @Column(name = "space_id", nullable = false, unique = true)
    private Long spaceId;

    @Column(name = "space_key", nullable = false, length = 255)
    private String spaceKey;

    @Column(name = "account_email", nullable = false, length = 255)
    private String accountEmail;

    @Column(name = "api_token_encrypted", nullable = false)
    private String apiTokenEncrypted;

    @Column(name = "linked_by", nullable = false)
    private UUID linkedBy;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;

    /** Null until the Knowledge Manager saves a selection: nothing is synchronised before (AC-009.5). */
    @Column(name = "default_selected")
    private Boolean defaultSelected;

    /** By Confluence content id; a mark counts for the content and everything below it (AC-009.28). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "page_marks", nullable = false, columnDefinition = "jsonb")
    private Map<String, Boolean> pageMarks = Map.of();

    @Enumerated(EnumType.STRING)
    @Column(name = "sync_state", nullable = false, length = 20)
    private SyncState syncState;

    @Column(name = "sync_reserved_at")
    private Instant syncReservedAt;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_sync_result", length = 20)
    private SyncResult lastSyncResult;

    @Column(name = "last_sync_error_code", length = 64)
    private String lastSyncErrorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SpaceConfluenceLink() {}

    public SpaceConfluenceLink(
            long spaceId, String spaceKey, String accountEmail, String apiTokenEncrypted, UUID linkedBy, Instant now) {
        this.spaceId = spaceId;
        this.spaceKey = spaceKey;
        this.accountEmail = accountEmail;
        this.apiTokenEncrypted = apiTokenEncrypted;
        this.linkedBy = linkedBy;
        this.linkedAt = now;
        this.syncState = SyncState.IDLE;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void replaceCredential(String accountEmail, String apiTokenEncrypted, Instant now) {
        this.accountEmail = accountEmail;
        this.apiTokenEncrypted = apiTokenEncrypted;
        this.updatedAt = now;
    }

    public void choosePages(boolean defaultSelected, Map<String, Boolean> pageMarks, Instant now) {
        this.defaultSelected = defaultSelected;
        this.pageMarks = Map.copyOf(pageMarks);
        this.updatedAt = now;
    }

    public boolean hasPageSelection() {
        return defaultSelected != null;
    }

    /** AC-009.28: the content's own mark, else its nearest marked ancestor's, else the default. */
    public boolean isSelected(String contentId, List<String> ancestorIdsNearestFirst) {
        return Stream.concat(Stream.of(contentId), ancestorIdsNearestFirst.stream())
                .map(pageMarks::get)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(Boolean.TRUE.equals(defaultSelected));
    }

    public boolean hasSameSelection(SpaceConfluenceLink other) {
        return Objects.equals(defaultSelected, other.defaultSelected) && pageMarks.equals(other.pageMarks);
    }

    /** AC-009.27: the selection changed during a run, so one more follows. */
    public void requeueSync(Instant now) {
        this.syncState = SyncState.QUEUED;
        this.syncReservedAt = now;
        this.updatedAt = now;
    }

    public void finishSync(SyncResult result, String errorCode, Instant now) {
        this.syncState = SyncState.IDLE;
        this.syncReservedAt = null;
        this.lastSyncAt = now;
        this.lastSyncResult = result;
        this.lastSyncErrorCode = errorCode;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public Long getSpaceId() {
        return spaceId;
    }

    public String getSpaceKey() {
        return spaceKey;
    }

    public String getAccountEmail() {
        return accountEmail;
    }

    public String getApiTokenEncrypted() {
        return apiTokenEncrypted;
    }

    public UUID getLinkedBy() {
        return linkedBy;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }

    public Boolean getDefaultSelected() {
        return defaultSelected;
    }

    public Map<String, Boolean> getPageMarks() {
        return pageMarks;
    }

    public SyncState getSyncState() {
        return syncState;
    }

    public Instant getSyncReservedAt() {
        return syncReservedAt;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public SyncResult getLastSyncResult() {
        return lastSyncResult;
    }

    public String getLastSyncErrorCode() {
        return lastSyncErrorCode;
    }

    public enum SyncState {
        IDLE,
        QUEUED,
        RUNNING
    }

    public enum SyncResult {
        SUCCEEDED,
        FAILED
    }
}
