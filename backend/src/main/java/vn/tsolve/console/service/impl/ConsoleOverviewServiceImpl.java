package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.ConsoleOverviewService;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;

@Service
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleOverviewServiceImpl implements ConsoleOverviewService {

    private static final Logger log = LoggerFactory.getLogger(ConsoleOverviewServiceImpl.class);

    private final WorkspaceCatalog catalog;
    private final WorkspaceLoadService load;
    private final WorkspaceSignupRepository signups;

    private final ConsoleProperties settings;
    private final Clock clock;

    public ConsoleOverviewServiceImpl(
            WorkspaceCatalog catalog,
            WorkspaceLoadService load,
            WorkspaceSignupRepository signups,
            ConsoleProperties settings,
            ObjectProvider<Clock> clocks) {
        this.catalog = catalog;
        this.load = load;
        this.signups = signups;
        this.settings = settings;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
    }

    @Override
    public ConsoleOverview overview() {
        Map<WorkspaceStatus, Long> counts = catalog.countByStatus();
        return new ConsoleOverview(
                counts.get(WorkspaceStatus.ACTIVE),
                counts.get(WorkspaceStatus.SUSPENDED),
                failing(),
                signups.countByStatus("PENDING_APPROVAL"),
                signups.countNeedingAction(settings.stuckBefore(clock.instant())),
                settings.grafanaPage("/d/tsolve-platform").orElse(null),
                settings.grafanaPage("/alerting/list").orElse(null),
                settings.progressPollSeconds());
    }

    /** Null when the load cannot be read, so that the catalog counts still show (AC-006.2). */
    private Long failing() {
        try {
            WorkspaceLoadList list = load.list(List.of(), List.of("FAILING"), null, null);
            return list.loadAvailable() ? (long) list.rows().size() : null;
        } catch (RuntimeException e) {
            log.warn("Failing Workspaces not counted; cause={}", e.getClass().getSimpleName());
            return null;
        }
    }
}
