package vn.tsolve.integration;

import org.springframework.stereotype.Component;
import vn.tsolve.analytics.service.port.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/** Bridges the dashboard's Working hours port to the bound Workspace's Working hours (AC-004.2, AC-006.7). */
@Component
public class DashboardWorkingHoursAdapter implements WorkingHours {

    private final vn.tsolve.common.workspace.WorkingHours hours;

    public DashboardWorkingHoursAdapter(vn.tsolve.common.workspace.WorkingHours hours) {
        this.hours = hours;
    }

    @Override
    public Schedule current() {
        WorkingHoursSettings settings = hours.current();
        return new Schedule(settings.timeZone(), settings.weekdays(), settings.start(), settings.end());
    }
}
