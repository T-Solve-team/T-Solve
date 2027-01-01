package vn.tsolve.project.dto;

/** One Jira issue type of the Settings tab; {@code standard} when the default of P19 supports it (AC-024.1). */
public record ProjectIssueTypeResponse(String id, String name, boolean standard) {}
