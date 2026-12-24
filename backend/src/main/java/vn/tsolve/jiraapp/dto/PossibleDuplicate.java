package vn.tsolve.jiraapp.dto;

/** The open issue this one may repeat (AC-015.20); {@code mayDecide} for a Resolver of the Project (AC-015.21). */
public record PossibleDuplicate(String issueKey, boolean mayDecide) {}
