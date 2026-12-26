package vn.tsolve.console.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.dto.WorkspaceLoadRow;

/** Every Workspace with its load and health (STORY-007). */
public interface WorkspaceLoadService {

    /**
     * The columns {@code sort} may name: the row's field names without {@code flags}, {@code grafanaUrl},
     * {@code createdAt} and {@code aiCallsFailedToday}.
     */
    Map<String, Function<WorkspaceLoadRow, Comparable<?>>> SORT_COLUMNS = Map.ofEntries(
            Map.entry("workspaceId", WorkspaceLoadRow::workspaceId),
            Map.entry("companyName", row -> row.companyName().toLowerCase(Locale.ROOT)),
            Map.entry("siteName", WorkspaceLoadRow::siteName),
            Map.entry("googleDomain", WorkspaceLoadRow::googleDomain),
            Map.entry("status", WorkspaceLoadRow::status),
            Map.entry("version", WorkspaceLoadRow::version),
            Map.entry("users", WorkspaceLoadRow::users),
            Map.entry("setupStage", WorkspaceLoadRow::setupStage),
            Map.entry("lastSignInAt", WorkspaceLoadRow::lastSignInAt),
            Map.entry("activeUsers7d", WorkspaceLoadRow::activeUsers7d),
            Map.entry("requestsPerMinute", WorkspaceLoadRow::requestsPerMinute),
            Map.entry("errorRate", WorkspaceLoadRow::errorRate),
            Map.entry("activeUsers24h", WorkspaceLoadRow::activeUsers24h),
            Map.entry("jobsWaiting", WorkspaceLoadRow::jobsWaiting),
            Map.entry("jobsFailed24h", WorkspaceLoadRow::jobsFailed24h),
            Map.entry("aiCallsToday", WorkspaceLoadRow::aiCallsToday),
            Map.entry("storageBytes", WorkspaceLoadRow::storageBytes),
            Map.entry("lastSyncAt", WorkspaceLoadRow::lastSyncAt),
            Map.entry("lastSyncResult", WorkspaceLoadRow::lastSyncResult),
            Map.entry("adminSignedIn", WorkspaceLoadRow::adminSignedIn));

    /**
     * The rows that match any chosen status, any chosen health (FAILING, HEAVY, UNKNOWN, JIRA_NOT_CONNECTED, NONE) and
     * {@code q}; an empty list or a null {@code q} filters nothing. {@code sort} is {@code column[,asc|desc]}; null gives
     * Failing first, then Heavy, Unknown, Jira not connected and the rest, each by requests per minute descending
     * (AC-007.5, AC-007.6).
     */
    WorkspaceLoadList list(List<String> status, List<String> health, String q, String sort);
}
