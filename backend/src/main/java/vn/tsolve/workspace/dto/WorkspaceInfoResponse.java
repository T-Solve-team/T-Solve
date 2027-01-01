package vn.tsolve.workspace.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(
        name = "WorkspaceInfo",
        requiredProperties = {
            "companyName",
            "jiraSiteUrl",
            "jiraAppConnected",
            "jiraAppTokenReceivedAt",
            "jiraAppVersion",
            "jiraAppUpdateAvailable",
            "jiraAppInstallUrl",
            "workingHours"
        })
public record WorkspaceInfoResponse(
        String companyName,
        String jiraSiteUrl,
        boolean jiraAppConnected,

        @Schema(nullable = true, description = "When the Jira App's token arrived; null while not connected.")
        Instant jiraAppTokenReceivedAt,

        @Schema(nullable = true, description = "The installed version of the Jira App; null when unknown.")
        String jiraAppVersion,

        @Schema(description = "True when a newer major version waits for an administrator of the Jira site.")
        boolean jiraAppUpdateAvailable,

        @Schema(nullable = true, description = "Where the Jira App is installed from; null when not configured.")
        String jiraAppInstallUrl,

        WorkingHoursDto workingHours) {}
