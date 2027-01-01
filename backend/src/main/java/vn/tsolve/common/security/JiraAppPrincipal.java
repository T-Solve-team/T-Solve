package vn.tsolve.common.security;

/**
 * Who a Jira App call comes from, read from its FIT. Which tenant database the site belongs to is discovery's
 * job, not this principal's.
 *
 * @param cloudId the Jira site's cloudId ({@code context.cloudId})
 * @param accountId the Atlassian user behind a UI call ({@code principal}); {@code null} for product events
 * @param apiBaseUrl where calls back to Jira go ({@code app.apiBaseUrl}); {@code null} when absent
 * @param projectKey the Jira project of the module that made the call ({@code context.extension.project.key}), signed
 *     by Forge so a user cannot change it (jira-app AC-010.13); {@code null} when the module has no project
 * @param appVersion the installed version of the Jira App ({@code app.appVersion}); {@code null} when absent
 * @param installationId this installation of the Jira App ({@code app.installationId}), new after each install;
 *     {@code null} when absent
 */
public record JiraAppPrincipal(
        String cloudId,
        String accountId,
        String apiBaseUrl,
        String projectKey,
        String appVersion,
        String installationId) {

    public JiraAppPrincipal(String cloudId, String accountId, String apiBaseUrl, String projectKey) {
        this(cloudId, accountId, apiBaseUrl, projectKey, null, null);
    }

    public JiraAppPrincipal(String cloudId, String accountId, String apiBaseUrl) {
        this(cloudId, accountId, apiBaseUrl, null, null, null);
    }
}
