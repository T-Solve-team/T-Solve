package vn.tsolve.analytics.service.impl;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.analytics.service.port.AssistSettings;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.analytics.service.port.TrackerIssueHistory;
import vn.tsolve.analytics.service.port.WorkingHours;
import vn.tsolve.analytics.service.port.WorkingHours.Schedule;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.SolutionUses;

@Component
public class DashboardPorts {
    static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Schedule DEFAULT_HOURS = new Schedule(
            DEFAULT_ZONE,
            Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
            LocalTime.of(8, 0),
            LocalTime.of(17, 0));
    private static final AssistSettingsHistory NO_HISTORY = new AssistSettingsHistory() {
        @Override
        public Optional<Instant> firstEnabledAt(UUID projectId) {
            return Optional.empty();
        }

        @Override
        public List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to) {
            return List.of();
        }
    };
    private static final SolutionUses NO_USES = new SolutionUses() {
        @Override
        public Map<String, SolutionUse> forIssues(Collection<String> issueKeys) {
            return null;
        }

        @Override
        public Optional<String> publishedTitle(UUID accountId, UUID ticketId) {
            return Optional.empty();
        }
    };

    private final ObjectProvider<AssistSettings> settings;
    private final ObjectProvider<AssistSettingsHistory> history;
    private final ObjectProvider<WorkingHours> hours;
    private final ObjectProvider<KnowledgeGapTopics> topics;
    private final ObjectProvider<SolutionUses> uses;
    private final ObjectProvider<TrackerIssueHistory> tracker;

    public DashboardPorts(
            ObjectProvider<AssistSettings> settings,
            ObjectProvider<AssistSettingsHistory> history,
            ObjectProvider<WorkingHours> hours,
            ObjectProvider<KnowledgeGapTopics> topics,
            ObjectProvider<SolutionUses> uses,
            ObjectProvider<TrackerIssueHistory> tracker) {
        this.settings = settings;
        this.history = history;
        this.hours = hours;
        this.topics = topics;
        this.uses = uses;
        this.tracker = tracker;
    }

    AssistSettings settings() {
        return settings.getIfAvailable(() -> projectId -> OptionalDouble.empty());
    }

    AssistSettingsHistory history() {
        return history.getIfAvailable(() -> NO_HISTORY);
    }

    Schedule schedule() {
        return hours.getIfAvailable(() -> () -> DEFAULT_HOURS).current();
    }

    Long openTopics(Set<UUID> departments) {
        return Optional.ofNullable(topics.getIfAvailable())
                .map(port -> port.openCount(departments))
                .orElse(null);
    }

    SolutionUses uses() {
        return uses.getIfAvailable(() -> NO_USES);
    }

    TrackerIssueHistory tracker() {
        return tracker.getIfAvailable(() -> (project, since) -> {
            throw new IllegalStateException("Tracker issue history is unavailable");
        });
    }

    static <T> T read(Supplier<T> call) {
        try {
            return call.get();
        } catch (RuntimeException failure) {
            // Even at debug level, the global error handler must not log a port's payload.
            throw new IllegalStateException("A dashboard data source failed");
        }
    }
}
