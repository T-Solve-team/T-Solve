package vn.tsolve.workspace.dto;

import java.util.UUID;

/**
 * A customer is removing the Jira App from the Workspace's site (AC-023.6). Published synchronously with the Workspace
 * bound, after its token is deleted.
 *
 * @param jiraSite the site address without its scheme, as shown to people
 * @param installationId the removed installation; null when Forge did not name it
 */
public record JiraAppRemoved(UUID workspaceId, String jiraSite, String installationId) {}
