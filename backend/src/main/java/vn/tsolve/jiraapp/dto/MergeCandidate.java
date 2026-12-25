package vn.tsolve.jiraapp.dto;

import java.util.UUID;

/**
 * The Solution very close to the one being submitted (jira-app AC-004.11). {@code similarity} is a whole percentage,
 * {@code ticketUrl} is null without a site address, and {@code canUse} tells whether the viewer, as a Resolver of the
 * Project, may record it as the issue's Solution (AC-004.14).
 */
public record MergeCandidate(UUID id, String title, String ticketUrl, int similarity, boolean canUse) {}
