package vn.tsolve.analytics.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Chatbot;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Coverage;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DayOutcome;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DepartmentCoverage;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Feedback;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.KnowledgeGaps;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Outcomes;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Period;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectOutcome;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Rate;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.analytics.repository.DashboardRepository.OutcomeCount;
import vn.tsolve.analytics.repository.DashboardRepository.TicketStatusCount;
import vn.tsolve.analytics.service.DashboardService;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.common.security.TSolveUser;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class DashboardServiceImpl implements DashboardService {
    private final DashboardRepository repository;
    private final Clock clock;
    private final DashboardPorts ports;
    private final DashboardIssueAssist issueAssist;

    public DashboardServiceImpl(
            DashboardRepository repository,
            ObjectProvider<Clock> clocks,
            DashboardPorts ports,
            TriageProperties triage) {
        this.repository = repository;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
        this.ports = ports;
        this.issueAssist = new DashboardIssueAssist(repository, ports, triage.minSimilarity());
    }

    @Override
    public KnowledgeDashboardResponse dashboard(
            TSolveUser user, String from, String to, String departmentId, String projectId) {
        var schedule = DashboardPorts.read(ports::schedule);
        DashboardPeriod period = DashboardPeriod.parse(from, to, clock, schedule.zone());
        DashboardScope scope = DashboardScope.resolve(user, departmentId, projectId, repository);
        var options = repository.findOptions(scope.ownDepartments());
        var ticketProjects = repository.findTicketProjectIds(scope.departments(), scope.projectId());
        // SQL has no empty "in ()".
        boolean hasProjects = !ticketProjects.isEmpty();
        var outcomeCounts = hasProjects
                ? repository.findOutcomeCounts(ticketProjects, period.start(), period.end(), period.zone())
                : List.<OutcomeCount>of();
        var statusCounts =
                hasProjects ? repository.findTicketStatusCounts(ticketProjects) : List.<TicketStatusCount>of();
        var freshness = repository.findFreshness();
        boolean hasRun = freshness.lastSuccessAt() != null;
        return new KnowledgeDashboardResponse(
                new Period(period.from(), period.to()),
                options,
                outcomes(period, outcomeCounts, statusCounts),
                coverage(statusCounts),
                hasProjects
                        ? repository.findFeedback(ticketProjects, period.start(), period.end())
                        : new Feedback(0, 0, null, List.of(), List.of()),
                new KnowledgeGaps(DashboardPorts.read(() -> ports.openTopics(
                        scope.departments() == null
                                ? Set.of()
                                : repository.findDepartmentPublicIds(scope.departments())))),
                issueAssist.read(scope, period, schedule, hasRun),
                chatbot(scope, period, hasRun),
                freshness);
    }

    private Chatbot chatbot(DashboardScope scope, DashboardPeriod period, boolean hasRun) {
        LocalDate countedThrough = hasRun ? repository.findCountedThrough().orElse(null) : null;
        if (countedThrough == null || countedThrough.isBefore(period.from())) {
            return new Chatbot(Rate.of(0, 0), countedThrough);
        }
        LocalDate lastDay = countedThrough.isBefore(period.to()) ? countedThrough : period.to();
        return new Chatbot(repository.findDeflection(scope.departments(), period.from(), lastDay), countedThrough);
    }

    private Outcomes outcomes(DashboardPeriod period, List<OutcomeCount> counts, List<TicketStatusCount> statuses) {
        var byDay = counts.stream().collect(Collectors.groupingBy(OutcomeCount::date));
        var perDay = period.days().stream()
                .map(day -> {
                    var totals = outcomeTotals(byDay.getOrDefault(day, List.of()));
                    return new DayOutcome(day, totals.approved(), totals.rejected(), totals.changesRequested());
                })
                .toList();
        // Preserve the query's case-insensitive name order and primary-key tie-breaker.
        var byProject = counts.stream()
                .collect(Collectors.groupingBy(OutcomeCount::projectId, LinkedHashMap::new, Collectors.toList()));
        var perProject = byProject.values().stream()
                .map(rows -> {
                    var project = rows.getFirst();
                    var totals = outcomeTotals(rows);
                    return new ProjectOutcome(
                            project.projectId(),
                            project.name(),
                            totals.approved(),
                            totals.rejected(),
                            totals.changesRequested());
                })
                .toList();
        var totals = outcomeTotals(counts);
        return new Outcomes(
                totals.approved(),
                totals.rejected(),
                totals.changesRequested(),
                share(totals.approved(), totals.approved() + totals.rejected() + totals.changesRequested()),
                countStatus(statuses, "PENDING_REVIEW"),
                countStatus(statuses, "EXPIRED"),
                countStatus(statuses, "NEEDS_UPDATE"),
                perDay,
                perProject);
    }

    private OutcomeTotals outcomeTotals(List<OutcomeCount> counts) {
        return new OutcomeTotals(
                counts.stream().mapToLong(OutcomeCount::approved).sum(),
                counts.stream().mapToLong(OutcomeCount::rejected).sum(),
                counts.stream().mapToLong(OutcomeCount::changesRequested).sum());
    }

    private Coverage coverage(List<TicketStatusCount> counts) {
        var byDepartment = counts.stream()
                .collect(Collectors.groupingBy(
                        TicketStatusCount::departmentId, LinkedHashMap::new, Collectors.toList()));
        var perDepartment = byDepartment.values().stream()
                .map(rows -> {
                    var department = rows.getFirst();
                    long published = countStatus(rows, "PUBLISHED");
                    long all = rows.stream().mapToLong(TicketStatusCount::count).sum();
                    return new DepartmentCoverage(
                            department.departmentId(), department.name(), published, all, share(published, all));
                })
                .toList();
        long published = perDepartment.stream()
                .mapToLong(DepartmentCoverage::publishedTickets)
                .sum();
        long all =
                perDepartment.stream().mapToLong(DepartmentCoverage::allTickets).sum();
        return new Coverage(published, all, share(published, all), perDepartment);
    }

    private long countStatus(List<TicketStatusCount> counts, String status) {
        return counts.stream()
                .filter(row -> row.status().equals(status))
                .mapToLong(TicketStatusCount::count)
                .sum();
    }

    private Double share(long numerator, long denominator) {
        return denominator == 0 ? null : (double) numerator / denominator;
    }

    private record OutcomeTotals(long approved, long rejected, long changesRequested) {}
}
