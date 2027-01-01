package vn.tsolve.tracker.dto;

import java.util.List;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;

/** The issue types of a Jira project in Jira's order; only {@code FOUND} carries types (AC-013.14, AC-013.15). */
public record TrackerIssueTypes(Outcome outcome, List<TrackerIssueType> types) {

    public TrackerIssueTypes {
        types = List.copyOf(types);
    }

    public static TrackerIssueTypes found(List<TrackerIssueType> types) {
        return new TrackerIssueTypes(Outcome.FOUND, types);
    }

    public static TrackerIssueTypes failed(Outcome outcome) {
        return new TrackerIssueTypes(outcome, List.of());
    }
}
