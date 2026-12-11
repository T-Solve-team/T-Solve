package vn.tsolve.analytics.service.impl;

import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToLongFunction;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.BaselineStatus;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.IssueAssist;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectRef;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Rate;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Threshold;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ThresholdChange;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.analytics.repository.DashboardRepository.AutomaticComments;
import vn.tsolve.analytics.repository.DashboardRepository.ResolvedIssue;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.analytics.service.port.WorkingHours.Schedule;
import vn.tsolve.ticket.service.SolutionUse;

final class DashboardIssueAssist {
    private final DashboardRepository repository;
    private final DashboardPorts ports;
    private final double defaultThreshold;

    DashboardIssueAssist(DashboardRepository repository, DashboardPorts ports, double defaultThreshold) {
        this.repository = repository;
        this.ports = ports;
        this.defaultThreshold = defaultThreshold;
    }

    IssueAssist read(DashboardScope scope, DashboardPeriod period, Schedule schedule, boolean hasRun) {
        List<ProjectRef> projects = repository.findAssistProjects(scope.departments(), scope.projectId());
        List<UUID> ids = projects.stream().map(ProjectRef::projectId).toList();
        List<AutomaticComments> comments =
                ids.isEmpty() ? List.of() : repository.findAutomaticComments(ids, period.start(), period.end());
        long total = sum(comments, AutomaticComments::total);
        Rate assistCoverage =
                ids.isEmpty() ? Rate.of(0, 0) : repository.findAssistCoverage(ids, period.start(), period.end());
        var history = DashboardPorts.read(ports::history);
        var thresholds = projects.stream()
                .map(project -> threshold(project, period, history))
                .toList();
        List<ResolvedIssue> resolved =
                hasRun && !ids.isEmpty() ? repository.findResolvedIssues(ids, period.start(), period.end()) : List.of();
        var baseline = baselines(period, schedule, projects, hasRun, history);
        var current = measure(resolved, schedule);
        var comparable = measure(
                resolved.stream()
                        .filter(issue -> baseline.containsKey(issue.projectId()))
                        .toList(),
                schedule);
        var pooled = baseline.values().stream().reduce(Measurement.EMPTY, Measurement::plus);
        double savings = comments.stream()
                .filter(project -> baseline.containsKey(project.projectId()))
                .mapToDouble(project ->
                        project.solved() * baseline.get(project.projectId()).meanHours())
                .sum();
        Double reduction = pooled.count() == 0
                        || comparable.count() == 0
                        || pooled.duration().isZero()
                ? null
                : (pooled.meanHours() - comparable.meanHours()) / pooled.meanHours();
        return new IssueAssist(
                total,
                Rate.of(sum(comments, AutomaticComments::solved), total),
                Rate.of(sum(comments, AutomaticComments::closed), total),
                Rate.of(sum(comments, AutomaticComments::handed), total),
                Rate.of(sum(comments, AutomaticComments::waiting), total),
                Rate.of(sum(comments, AutomaticComments::accurate), sum(comments, AutomaticComments::answered)),
                assistCoverage,
                resolverUse(resolved),
                thresholds,
                current.roundedMean(),
                current.count(),
                baseline.isEmpty() ? BaselineStatus.NOT_ENOUGH_DATA : BaselineStatus.AVAILABLE,
                pooled.roundedMean(),
                pooled.count(),
                reduction,
                baseline.isEmpty() ? null : roundHours(savings),
                projects.stream()
                        .filter(project -> !baseline.containsKey(project.projectId()))
                        .toList());
    }

    private Threshold threshold(ProjectRef project, DashboardPeriod period, AssistSettingsHistory history) {
        double threshold = DashboardPorts.read(() -> ports.settings().confidenceThreshold(project.projectId()))
                .orElse(defaultThreshold);
        var changes =
                DashboardPorts.read(() -> history.thresholdChanges(project.projectId(), period.start(), period.end()))
                        .stream()
                        .filter(change -> !change.at().isBefore(period.start())
                                && change.at().isBefore(period.end()))
                        .sorted(Comparator.comparing(AssistSettingsHistory.ThresholdChange::at))
                        .map(change -> new ThresholdChange(
                                change.at(),
                                change.oldValue() == null
                                        ? defaultThreshold
                                        : change.oldValue().doubleValue(),
                                change.newValue() == null
                                        ? defaultThreshold
                                        : change.newValue().doubleValue()))
                        .toList();
        return new Threshold(project.projectId(), project.name(), threshold, changes);
    }

    private Map<UUID, Measurement> baselines(
            DashboardPeriod period,
            Schedule schedule,
            List<ProjectRef> projects,
            boolean hasRun,
            AssistSettingsHistory history) {
        Map<UUID, Measurement> result = new LinkedHashMap<>();
        if (hasRun) {
            for (var project : projects) {
                DashboardPorts.read(() -> history.firstEnabledAt(project.projectId()))
                        .ifPresent(enabledAt -> {
                            var start = enabledAt
                                    .atZone(period.zone())
                                    .minusMonths(3)
                                    .toInstant();
                            var measured = measure(
                                    repository.findResolvedIssues(List.of(project.projectId()), start, enabledAt),
                                    schedule);
                            if (measured.count() >= 10) {
                                result.put(project.projectId(), measured);
                            }
                        });
            }
        }
        return result;
    }

    private Rate resolverUse(List<ResolvedIssue> resolved) {
        var candidates = resolved.stream()
                .filter(issue -> issue.bestTicketId() != null)
                .filter(issue -> "HANDED_TO_PERSON".equals(issue.outcome()) || "REOPENED".equals(issue.outcome()))
                .toList();
        Map<String, SolutionUse> uses = DashboardPorts.read(() -> ports.uses()
                .forIssues(candidates.stream().map(ResolvedIssue::issueKey).toList()));
        if (uses == null) {
            return null;
        }
        long matched = candidates.stream()
                .filter(candidate -> {
                    var use = uses.get(candidate.issueKey());
                    return use != null && candidate.bestTicketId().equals(use.ticketId());
                })
                .count();
        return Rate.of(matched, candidates.size());
    }

    private static Measurement measure(List<ResolvedIssue> resolved, Schedule schedule) {
        var total = Measurement.EMPTY;
        for (var issue : resolved) {
            if (!"CLOSED_NO_RESPONSE".equals(issue.outcome())) {
                total = new Measurement(
                        total.duration().plus(WorkingTime.between(issue.createdAt(), issue.resolvedAt(), schedule)),
                        total.count() + 1);
            }
        }
        return total;
    }

    private static double roundHours(double hours) {
        return Math.round(hours * 10) / 10.0;
    }

    private static long sum(List<AutomaticComments> comments, ToLongFunction<AutomaticComments> metric) {
        return comments.stream().mapToLong(metric).sum();
    }

    private record Measurement(Duration duration, long count) {
        private static final Measurement EMPTY = new Measurement(Duration.ZERO, 0);

        Measurement plus(Measurement other) {
            return new Measurement(duration.plus(other.duration), count + other.count);
        }

        double meanHours() {
            return (duration.getSeconds() + duration.getNano() / 1e9) / 3600 / count;
        }

        Double roundedMean() {
            return count == 0 ? null : roundHours(meanHours());
        }
    }
}
