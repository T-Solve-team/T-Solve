package vn.tsolve.platform.dto;

import java.util.Optional;
import java.util.UUID;

public record WorkspaceSummary(
        UUID id,
        String siteName,
        String companyName,
        WorkspaceStatus status,
        String googleDomain,
        Optional<String> keycloakOrganizationId,
        Optional<String> jiraSiteUrl,
        Optional<String> jiraCloudId,
        int version) {
    public WorkspaceSummary(
            UUID id,
            String siteName,
            String companyName,
            WorkspaceStatus status,
            String googleDomain,
            Optional<String> keycloakOrganizationId,
            Optional<String> jiraSiteUrl,
            Optional<String> jiraCloudId) {
        this(id, siteName, companyName, status, googleDomain, keycloakOrganizationId, jiraSiteUrl, jiraCloudId, 0);
    }
}
