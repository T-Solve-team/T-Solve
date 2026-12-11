package vn.tsolve.workspace.hours;

import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;
import vn.tsolve.workspace.service.impl.BoundWorkspace;

/**
 * The bound Workspace's Working hours (STORY-018). WH4: the row is read on every call, no cache, so hours saved through
 * the Workspace update apply to the next call (AC-018.9).
 */
@Service
@Transactional(readOnly = true)
public class WorkspaceWorkingHours implements WorkingHours {

    private final BoundWorkspace bound;
    private final WorkspaceInfoRepository repository;

    public WorkspaceWorkingHours(BoundWorkspace bound, WorkspaceInfoRepository repository) {
        this.bound = bound;
        this.repository = repository;
    }

    @Override
    public WorkingHoursSettings current() {
        // AC-018.2: a Workspace not set up yet counts in the default (WH-E12).
        return repository.findById(bound.id()).map(WorkspaceInfo::workingHours).orElse(WorkingHoursSettings.DEFAULT);
    }

    @Override
    public Instant plus(Instant from, Duration workingTime) {
        return WorkingTimeCalculator.plus(current(), from, workingTime);
    }

    @Override
    public Duration between(Instant from, Instant to) {
        return WorkingTimeCalculator.between(current(), from, to);
    }
}
