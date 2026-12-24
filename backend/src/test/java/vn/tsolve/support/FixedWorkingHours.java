package vn.tsolve.support;

import java.time.Duration;
import java.time.Instant;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/** Working hours that never change, for tests that only need the Workspace's zone and weekdays. */
public record FixedWorkingHours(WorkingHoursSettings current) implements WorkingHours {

    public static final FixedWorkingHours DEFAULT = new FixedWorkingHours(WorkingHoursSettings.DEFAULT);

    @Override
    public Instant plus(Instant from, Duration workingTime) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Duration between(Instant from, Instant to) {
        throw new UnsupportedOperationException();
    }
}
