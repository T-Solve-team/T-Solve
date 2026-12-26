package vn.tsolve.console.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.tsolve.platform.dto.WorkspaceStatus;

/** One Workspace of the load table (AC-007.1); a load field is null when there is no figure. */
public record WorkspaceLoadRow(
        UUID workspaceId,
        String companyName,
        String siteName,
        String googleDomain,
        WorkspaceStatus status,
        int version,
        Long users,
        SetupStage setupStage,
        Instant createdAt,
        Instant lastSignInAt,
        Long activeUsers7d,
        Double requestsPerMinute,
        Double errorRate,
        Long activeUsers24h,
        Long jobsWaiting,
        Long jobsFailed24h,
        Long aiCallsToday,
        Long aiCallsFailedToday,
        Long storageBytes,
        Instant lastSyncAt,
        SyncResult lastSyncResult,
        List<WorkspaceFlag> flags,
        String grafanaUrl,
        boolean adminSignedIn) {

    /** Declared in step order, which is the sort order of the column (AC-007.13). */
    public enum SetupStage {
        APPROVED,
        ADMIN_SIGNED_IN,
        JIRA_CONNECTED,
        SET_UP
    }

    public enum SyncResult {
        SUCCEEDED,
        FAILED
    }
}
