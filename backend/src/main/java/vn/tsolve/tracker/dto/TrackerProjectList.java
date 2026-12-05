package vn.tsolve.tracker.dto;

import java.util.List;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;

/**
 * The Jira projects the Workspace's Jira App can see (STORY-015): only {@code FOUND} carries projects; any other
 * outcome has none, so no partial list crosses the boundary.
 */
public record TrackerProjectList(Outcome outcome, List<TrackerProjectRef> projects) {

    public TrackerProjectList {
        projects = List.copyOf(projects);
    }

    public static TrackerProjectList found(List<TrackerProjectRef> projects) {
        return new TrackerProjectList(Outcome.FOUND, projects);
    }

    public static TrackerProjectList failed(Outcome outcome) {
        return new TrackerProjectList(outcome, List.of());
    }
}
