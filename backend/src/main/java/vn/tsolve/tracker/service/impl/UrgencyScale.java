package vn.tsolve.tracker.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;
import vn.tsolve.tracker.dto.Urgency;
import vn.tsolve.tracker.dto.Urgency.Source;

/** Gives Issues an urgency level at one moment, from their SLA, due date and priority (AC-023.10 to AC-023.13). */
class UrgencyScale {

    private static final int HIGHEST = 5;
    private static final int DEFAULT_LEVEL = 3;
    private static final Map<String, Integer> PRIORITIES =
            Map.of("highest", 5, "high", 4, "medium", 3, "low", 2, "lowest", 1);
    /** Far above every limit; keeps the day walk of the Working hours short for a due date in a distant year. */
    private static final Duration FURTHEST = Duration.ofDays(366);

    private final WorkingHours workingHours;
    private final List<Integer> limits;
    private final Instant now;
    private final Map<Instant, Integer> levels = new HashMap<>();

    /** @param limits Working hours below which a deadline has the level 5, 4, 3 and 2 */
    UrgencyScale(WorkingHours workingHours, List<Integer> limits, Instant now) {
        this.workingHours = workingHours;
        this.limits = limits;
        this.now = now;
    }

    Urgency of(TrackerUrgencyFields issue) {
        Urgency highest = new Urgency(0, Source.NONE);
        if (issue.slaBreachAt() != null) {
            highest = higher(highest, deadlineLevel(issue.slaBreachAt()), Source.SLA);
        }
        if (issue.dueDate() != null) {
            highest = higher(highest, deadlineLevel(endOf(issue.dueDate())), Source.DUE_DATE);
        }
        if (issue.priorityName() != null) {
            String name = issue.priorityName().strip().toLowerCase(Locale.ROOT);
            highest = higher(highest, PRIORITIES.getOrDefault(name, 0), Source.PRIORITY);
        }
        return highest.level() == 0 ? new Urgency(DEFAULT_LEVEL, Source.NONE) : highest;
    }

    private static Urgency higher(Urgency current, int level, Source source) {
        return level > current.level() ? new Urgency(level, source) : current;
    }

    private Instant endOf(LocalDate day) {
        return day.plusDays(1).atStartOfDay(workingHours.current().timeZone()).toInstant();
    }

    private int deadlineLevel(Instant deadline) {
        return levels.computeIfAbsent(deadline, this::countLevel);
    }

    private int countLevel(Instant deadline) {
        Instant furthest = now.plus(FURTHEST);
        Duration left = workingHours.between(now, deadline.isAfter(furthest) ? furthest : deadline);
        for (int i = 0; i < limits.size(); i++) {
            if (left.compareTo(Duration.ofHours(limits.get(i))) < 0) {
                return HIGHEST - i;
            }
        }
        return HIGHEST - limits.size();
    }
}
