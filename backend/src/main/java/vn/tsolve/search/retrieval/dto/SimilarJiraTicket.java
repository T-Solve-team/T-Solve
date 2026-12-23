package vn.tsolve.search.retrieval.dto;

/** A past Jira ticket of a Project near an issue (AC-016.2); {@code issueKey} is {@code ticket.source_ticket_id}. */
public record SimilarJiraTicket(String issueKey, double similarity) {}
