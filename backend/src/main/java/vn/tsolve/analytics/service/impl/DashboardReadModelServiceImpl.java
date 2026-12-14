package vn.tsolve.analytics.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.analytics.repository.DashboardReadModelRepository;
import vn.tsolve.analytics.repository.DashboardReadModelRepository.IssueSnapshot;
import vn.tsolve.analytics.repository.DashboardReadModelRepository.ProjectCursor;
import vn.tsolve.analytics.service.DashboardReadModelService;
import vn.tsolve.analytics.service.port.TrackerIssueHistory.Issue;

@Service
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class DashboardReadModelServiceImpl implements DashboardReadModelService {
    private static final Logger log = LoggerFactory.getLogger(DashboardReadModelServiceImpl.class);
    private final DashboardReadModelRepository repository;
    private final DashboardPorts ports;
    private final Clock clock;
    private final TransactionTemplate write;

    public DashboardReadModelServiceImpl(
            DashboardReadModelRepository repository,
            DashboardPorts ports,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.ports = ports;
        this.clock = clock;
        this.write = new TransactionTemplate(transactionManager);
    }

    @Override
    public void refresh() {
        Instant startedAt = clock.instant();
        try {
            ZoneId zone = ports.schedule().zone();
            LocalDate today = startedAt.atZone(zone).toLocalDate();
            // Read Jira before starting the database transaction. An unreadable page invalidates the Project result.
            var refreshed = repository.findActiveProjects().stream()
                    .map(project -> readProject(project, since(project, today, zone)))
                    .toList();
            write.execute(status -> store(startedAt, today, zone, refreshed))
                    .ifPresent(succeeded ->
                            log.info("Dashboard refresh succeeded={}, Projects={}", succeeded, refreshed.size()));
        } catch (RuntimeException failure) {
            try {
                write.executeWithoutResult(status -> repository.recordRun(null, startedAt, false));
            } catch (RuntimeException recordingFailure) {
                log.warn("Dashboard failure could not be recorded");
            }
            // JobRunr retries whole-run failures and may log the exception. Keep Jira bodies and SQL values out of it.
            throw new IllegalStateException("Dashboard read model refresh failed");
        }
    }

    private Instant since(ProjectCursor project, LocalDate today, ZoneId zone) {
        if (project.hasIssues() && project.previousSuccess() != null) {
            return project.previousSuccess();
        }
        Instant lookback = today.minusDays(366).atStartOfDay(zone).toInstant();
        return ports.history()
                .firstEnabledAt(project.projectId())
                .map(enabled -> enabled.atZone(zone).minusMonths(3).toInstant())
                .filter(baseline -> baseline.isBefore(lookback))
                .orElse(lookback);
    }

    private ProjectRefresh readProject(ProjectCursor project, Instant since) {
        try {
            var issues = ports.tracker().issues(project.projectKey(), since).stream()
                    .map(DashboardReadModelServiceImpl::snapshot)
                    .toList();
            return new ProjectRefresh(project, Optional.of(issues));
        } catch (RestClientResponseException failure) {
            log.warn(
                    "Dashboard Project {} failed with HTTP {}",
                    project.projectKey(),
                    failure.getStatusCode().value());
        } catch (RuntimeException failure) {
            log.warn("Dashboard Project {} failed", project.projectKey());
        }
        return new ProjectRefresh(project, Optional.empty());
    }

    private static IssueSnapshot snapshot(Issue item) {
        Instant resolvedAt = null;
        if ("done".equalsIgnoreCase(item.statusCategory())) {
            resolvedAt = item.resolvedAt() == null ? item.statusCategoryChangedAt() : item.resolvedAt();
        }
        return new IssueSnapshot(item.issueKey(), item.createdAt(), resolvedAt, item.reporterAccountId());
    }

    private Optional<Boolean> store(Instant startedAt, LocalDate today, ZoneId zone, List<ProjectRefresh> projects) {
        repository.lockRuns();
        if (repository.hasNewerRun(startedAt)) {
            return Optional.empty();
        }
        for (var refresh : projects) {
            var id = refresh.project().projectId();
            refresh.issues().ifPresent(issues -> repository.storeIssues(id, issues));
            repository.recordRun(id, startedAt, refresh.issues().isPresent());
        }
        boolean succeeded =
                projects.stream().allMatch(project -> project.issues().isPresent());
        if (succeeded) {
            repository.publishIssues();
            // A failed Project can hide an Issue that disproves deflection. Only freeze counts with complete history.
            LocalDate first =
                    repository.findCountedThrough().map(day -> day.plusDays(1)).orElse(today.minusDays(30));
            LocalDate end = today.minusDays(2);
            for (LocalDate day = first; day.isBefore(end); day = day.plusDays(1)) {
                repository.countChatbotDay(
                        day,
                        day.atStartOfDay(zone).toInstant(),
                        day.plusDays(1).atStartOfDay(zone).toInstant());
            }
        }
        repository.recordRun(null, startedAt, succeeded);
        return Optional.of(succeeded);
    }

    private record ProjectRefresh(ProjectCursor project, Optional<List<IssueSnapshot>> issues) {}
}
