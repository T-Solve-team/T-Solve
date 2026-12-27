package vn.tsolve.tracker.dto;

/**
 * A workflow step Jira offers for an issue now (AC-024.5).
 *
 * @param blocked it has a required field without a default value, so T-Solve cannot make it (AC-024.8)
 */
public record TrackerTransition(String id, String statusName, String statusCategory, boolean blocked) {}
