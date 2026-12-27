package vn.tsolve.tracker.dto;

import java.time.Instant;
import java.time.LocalDate;

/**
 * What Jira says about how urgent an issue is, and who it is assigned to (AC-023.2, AC-023.13). Each field is null when
 * Jira has none; {@code slaBreachAt} is null too while the SLA is paused or completed.
 */
public record TrackerUrgencyFields(
        String assigneeAccountId, String priorityName, LocalDate dueDate, Instant slaBreachAt) {}
