package vn.tsolve.common.workspace;

import java.time.Duration;
import java.time.Instant;

/**
 * Working hours and working-time arithmetic for the bound Workspace (AC-018.1, AC-018.4, AC-018.6). Calls without a
 * bound Workspace throw {@link IllegalStateException} (AC-018.3).
 */
public interface WorkingHours {
    WorkingHoursSettings current();

    Instant plus(Instant from, Duration workingTime);

    Duration between(Instant from, Instant to);
}
