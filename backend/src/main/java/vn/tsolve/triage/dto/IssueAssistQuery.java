package vn.tsolve.triage.dto;

/** Raw query values, so validation can return the SRS code for each malformed filter. */
public record IssueAssistQuery(
        String outcome, String classification, String projectId, String from, String to, String page, String size) {}
