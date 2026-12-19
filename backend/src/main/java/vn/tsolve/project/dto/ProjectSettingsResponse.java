package vn.tsolve.project.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Stored Issue Assist settings of a Project together with the Workspace defaults (AC-018.1). */
public record ProjectSettingsResponse(
        boolean assistEnabled,
        BigDecimal confidenceThreshold,
        AutoClose autoClose,
        UUID defaultResolverId,
        NeedsUpdate needsUpdate,
        int reviewRange,
        Defaults defaults) {

    public record AutoClose(boolean enabled, int reminderHours, int closeHours) {}

    public record NeedsUpdate(BigDecimal helpfulRate, Integer minRatings, Integer wrongMarks, Integer wrongDays) {}

    public record Defaults(
            BigDecimal confidenceThreshold, BigDecimal helpfulRate, int minRatings, int wrongMarks, int wrongDays) {}
}
