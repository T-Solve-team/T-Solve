package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.WorkspaceFlag;
import vn.tsolve.console.dto.WorkspaceFlag.Code;
import vn.tsolve.console.dto.WorkspaceFlag.Kind;
import vn.tsolve.console.dto.WorkspaceFlag.Reason;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.dto.WorkspaceLoadRow;
import vn.tsolve.console.dto.WorkspaceLoadRow.SetupStage;
import vn.tsolve.console.dto.WorkspaceLoadRow.SyncResult;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.console.service.impl.PrometheusLoadReader.Figures;
import vn.tsolve.identity.dto.SignInActivity;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

@Service
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class WorkspaceLoadServiceImpl implements WorkspaceLoadService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceLoadServiceImpl.class);

    // The table refreshes every 30 s; this keeps it from opening every Workspace database each time (E18).
    private static final Duration USERS_CACHE = Duration.ofSeconds(60);

    private static final Duration SIGN_IN_WINDOW = Duration.ofDays(7);

    private record Cached<T>(T value, Instant readAt) {}

    private final WorkspaceCatalog catalog;
    private final WorkspaceAccountReader accounts;
    private final PrometheusLoadReader load;
    private final ConsoleProperties properties;
    private final Clock clock;
    private final Map<UUID, Cached<Long>> users = new ConcurrentHashMap<>();
    private final Map<UUID, Cached<Boolean>> admins = new ConcurrentHashMap<>();
    private final Map<UUID, Cached<SignInActivity>> activities = new ConcurrentHashMap<>();

    public WorkspaceLoadServiceImpl(
            WorkspaceCatalog catalog,
            WorkspaceAccountReader accounts,
            PrometheusLoadReader load,
            ConsoleProperties properties,
            Clock clock) {
        this.catalog = catalog;
        this.accounts = accounts;
        this.load = load;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public WorkspaceLoadList list(List<String> status, List<String> health, String q, String sort) {
        Instant now = clock.instant();
        Optional<Map<String, Figures>> figures = load.read(now);
        String search = q == null ? "" : q.toLowerCase(Locale.ROOT);
        List<WorkspaceLoadRow> rows = catalog.findAll().stream()
                .filter(workspace ->
                        status.isEmpty() || status.contains(workspace.status().name()))
                .filter(workspace ->
                        workspace.companyName().toLowerCase(Locale.ROOT).contains(search)
                                || workspace.siteName().toLowerCase(Locale.ROOT).contains(search))
                .map(workspace -> row(
                        workspace,
                        figures.map(all -> all.get(workspace.siteName())).orElse(Figures.NONE),
                        figures.isPresent(),
                        now))
                .filter(row -> health.isEmpty() || matches(row, health))
                .sorted(order(sort))
                .toList();
        return new WorkspaceLoadList(figures.isPresent(), now, properties.refreshSeconds(), rows);
    }

    private WorkspaceLoadRow row(WorkspaceSummary workspace, Figures figures, boolean loadAvailable, Instant now) {
        UUID id = workspace.id();
        Long userCount = cached(users, id, now, "Users not counted", () -> accounts.countActiveAccounts(id));
        Boolean adminSignedIn = cached(admins, id, now, "Admin sign-in not read", () -> accounts.hasAdminSignedIn(id));
        SignInActivity activity = cached(
                activities,
                id,
                now,
                "Sign-in activity not read",
                () -> accounts.signInActivity(id, now.minus(SIGN_IN_WINDOW)));
        return new WorkspaceLoadRow(
                id,
                workspace.companyName(),
                workspace.siteName(),
                workspace.googleDomain(),
                workspace.status(),
                workspace.version(),
                userCount,
                setupStage(workspace.createdAt(), adminSignedIn, figures, loadAvailable),
                workspace.createdAt(),
                activity == null ? null : activity.lastSignInAt().orElse(null),
                activity == null ? null : activity.signedInSince(),
                figures.requestsPerMinute(),
                figures.errorRate(),
                figures.activeUsers24h(),
                figures.jobsWaiting(),
                figures.jobsFailed24h(),
                figures.aiCallsToday(),
                figures.aiCallsFailedToday(),
                figures.storageBytes(),
                figures.lastSyncAt(),
                figures.lastSyncResult(),
                workspace.status() == WorkspaceStatus.SUSPENDED ? List.of() : flags(figures, loadAvailable, now),
                properties.grafanaDashboardFor(workspace.siteName()).orElse(null),
                // True when the read failed: no resend button for a Workspace we cannot read (fail closed).
                adminSignedIn == null || adminSignedIn);
    }

    /** The latest step done; null ("Unknown") when any step cannot be read (AC-007.13, AC-007.14). */
    private static SetupStage setupStage(
            Instant createdAt, Boolean adminSignedIn, Figures figures, boolean loadAvailable) {
        if (!loadAvailable || createdAt == null || adminSignedIn == null || figures.jiraConnected() == null) {
            return null;
        }
        if (figures.peopleSynced()) {
            return SetupStage.SET_UP;
        }
        if (figures.jiraConnected()) {
            return SetupStage.JIRA_CONNECTED;
        }
        return adminSignedIn ? SetupStage.ADMIN_SIGNED_IN : SetupStage.APPROVED;
    }

    /**
     * Null when the Workspace's database cannot be read: the rest of the table still answers. A failed read is not
     * cached.
     */
    private <T> T cached(Map<UUID, Cached<T>> cache, UUID workspaceId, Instant now, String failure, Supplier<T> read) {
        Cached<T> hit = cache.get(workspaceId);
        if (hit != null && now.isBefore(hit.readAt().plus(USERS_CACHE))) {
            return hit.value();
        }
        try {
            T value = read.get();
            cache.put(workspaceId, new Cached<>(value, now));
            return value;
        } catch (RuntimeException e) {
            // Type only: a message can hold an email or the database URL.
            log.warn(
                    "{}; workspaceId={}, cause={}",
                    failure,
                    workspaceId,
                    e.getClass().getSimpleName());
            return null;
        }
    }

    private List<WorkspaceFlag> flags(Figures figures, boolean loadAvailable, Instant now) {
        List<Reason> failing = new ArrayList<>();
        // The minimum traffic is counted over the 5 minutes of the error rate (AC-007.3).
        if (figures.errorRate() != null
                && figures.errorRate() > properties.failingErrorRate()
                && figures.requestsPerMinute() != null
                && Math.round(figures.requestsPerMinute() * 5) >= properties.failingMinRequests()) {
            failing.add(new Reason(Code.ERROR_RATE, figures.errorRate(), properties.failingErrorRate()));
        }
        if (figures.jobsFailed24h() != null && figures.jobsFailed24h() > 0) {
            failing.add(new Reason(Code.JOB_FAILED, figures.jobsFailed24h(), 0));
        }
        if (figures.lastSyncResult() == SyncResult.FAILED) {
            failing.add(new Reason(Code.SYNC_FAILED, 0, 0));
        }
        if (figures.lastSyncAt() != null) {
            Duration age = Duration.between(figures.lastSyncAt(), now);
            if (age.compareTo(Duration.ofHours(properties.staleSyncHours())) > 0) {
                failing.add(new Reason(Code.SYNC_STALE, age.toSeconds() / 3600.0, properties.staleSyncHours()));
            }
        }
        List<Reason> heavy = new ArrayList<>();
        if (figures.requestsPerMinute() != null && figures.requestsPerMinute() > properties.heavyRpm()) {
            heavy.add(new Reason(Code.REQUESTS_PER_MINUTE, figures.requestsPerMinute(), properties.heavyRpm()));
        }
        if (figures.jobsWaiting() != null && figures.jobsWaiting() > properties.heavyJobsWaiting()) {
            heavy.add(new Reason(Code.JOBS_WAITING, figures.jobsWaiting(), properties.heavyJobsWaiting()));
        }
        List<WorkspaceFlag> flags = new ArrayList<>();
        if (!failing.isEmpty()) {
            flags.add(new WorkspaceFlag(Kind.FAILING, failing));
        }
        if (!heavy.isEmpty()) {
            flags.add(new WorkspaceFlag(Kind.HEAVY, heavy));
        }
        // "No problem" must not hide a figure that is missing (AC-007.8, AC-007.11).
        if (flags.isEmpty() && !loadAvailable) {
            flags.add(flag(Kind.UNKNOWN, Code.LOAD_UNAVAILABLE));
        } else if (flags.isEmpty()
                && (figures.jobsFailed24h() == null
                        || figures.jobsWaiting() == null
                        || figures.jiraConnected() == null)) {
            flags.add(flag(Kind.UNKNOWN, Code.FIGURES_MISSING));
        }
        if (Boolean.FALSE.equals(figures.jiraConnected())) {
            flags.add(flag(Kind.JIRA_NOT_CONNECTED, Code.JIRA_NOT_CONNECTED));
        }
        return flags;
    }

    private static WorkspaceFlag flag(Kind kind, Code code) {
        return new WorkspaceFlag(kind, List.of(new Reason(code, 0, 0)));
    }

    private static boolean matches(WorkspaceLoadRow row, List<String> health) {
        if (row.flags().isEmpty()) {
            return row.status() == WorkspaceStatus.ACTIVE && health.contains("NONE");
        }
        return row.flags().stream().anyMatch(flag -> health.contains(flag.kind().name()));
    }

    /** Empty values come last in both directions. */
    private static Comparator<WorkspaceLoadRow> order(String sort) {
        if (sort == null || sort.isBlank()) {
            return Comparator.comparingInt(WorkspaceLoadServiceImpl::rank)
                    .thenComparing(by(WorkspaceLoadRow::requestsPerMinute, true));
        }
        String[] parts = sort.split(",", 2);
        return by(SORT_COLUMNS.get(parts[0]), parts.length == 2 && parts[1].equals("desc"));
    }

    @SuppressWarnings("unchecked")
    private static Comparator<WorkspaceLoadRow> by(
            Function<WorkspaceLoadRow, ? extends Comparable<?>> column, boolean descending) {
        Comparator<Comparable<Object>> natural = descending ? Comparator.reverseOrder() : Comparator.naturalOrder();
        return Comparator.comparing(row -> (Comparable<Object>) column.apply(row), Comparator.nullsLast(natural));
    }

    private static int rank(WorkspaceLoadRow row) {
        // Kind is declared, and the flags are added, in the order of AC-007.5.
        return row.flags().isEmpty()
                ? Kind.values().length
                : row.flags().get(0).kind().ordinal();
    }
}
