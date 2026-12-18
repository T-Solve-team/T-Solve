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
        Double requestsPerMinute,
        Double errorRate,
        Long activeUsers24h,
        Long jobsWaiting,
        Long jobsFailed24h,
        Long aiCallsToday,
        Long storageBytes,
        Instant lastSyncAt,
        SyncResult lastSyncResult,
        List<WorkspaceFlag> flags,
        String grafanaUrl,
        boolean adminSignedIn) {

    public enum SyncResult {
        SUCCEEDED,
        FAILED
    }
}
