package vn.tsolve.tracker.dto;

import java.util.List;

/** One page of {@code GET /rest/api/3/project/search} (STORY-015). */
public record TrackerProjectPage(List<TrackerProjectRef> projects, boolean isLast) {

    public TrackerProjectPage {
        projects = List.copyOf(projects);
    }
}
