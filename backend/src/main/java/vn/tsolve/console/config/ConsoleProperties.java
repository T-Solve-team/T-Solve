package vn.tsolve.console.config;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** The configuration names of the platform-console spec, with its defaults (application.yml maps each name). */
@ConfigurationProperties(prefix = "tsolve.console")
public record ConsoleProperties(
        @DefaultValue({"gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "live.com", "icloud.com"})
        List<String> signupFreeEmailDomains,

        @DefaultValue("10") int signupCodeTtlMinutes,
        @DefaultValue("5") int signupCodeMaxAttempts,
        @DefaultValue("60") int signupCodeResendSeconds,
        @DefaultValue("5") int signupCodeMaxPerEmailHour,
        @DefaultValue("10") int signupCodeMaxPerIpHour,
        @DefaultValue("30") int signupEmailCheckMaxPerIpMinute,
        @DefaultValue("30") int signupVerifiedMinutes,
        @DefaultValue("30") int signupSiteCheckMaxPerTokenMinute,
        @DefaultValue("10") int signupProvisioningTimeoutMinutes,
        @DefaultValue("0.05") double failingErrorRate,
        @DefaultValue("20") int failingMinRequests,
        @DefaultValue("24") int staleSyncHours,
        @DefaultValue("300") int heavyRpm,
        @DefaultValue("100") int heavyJobsWaiting,
        @DefaultValue("30") int refreshSeconds,
        String grafanaTenantDashboardUrl,
        String prometheusUrl,
        String signupTokenSecret,
        @DefaultValue("3s") Duration signupMxTimeout,
        @DefaultValue("24h") Duration signupCodeRetention) {

    /** The placeholder of {@code GRAFANA_TENANT_DASHBOARD_URL} that the Workspace's site name replaces (AC-007.9). */
    public static final String SITE_NAME_TOKEN = "{siteName}";

    public ConsoleProperties {
        signupFreeEmailDomains = signupFreeEmailDomains == null ? List.of() : List.copyOf(signupFreeEmailDomains);
    }

    @Override
    public String toString() {
        return "ConsoleProperties[redacted]";
    }

    /** False when the variable is unset or holds no {@code {siteName}}: the Console then shows no link (AC-007.10). */
    public boolean hasGrafanaLink() {
        return grafanaTenantDashboardUrl != null
                && !grafanaTenantDashboardUrl.isBlank()
                && grafanaTenantDashboardUrl.contains(SITE_NAME_TOKEN);
    }

    /**
     * The Workspace's "Tenant load" dashboard (AC-007.9). A site name is an RFC 1123 label, so it needs no encoding.
     */
    public Optional<String> grafanaDashboardFor(String siteName) {
        if (!hasGrafanaLink() || siteName == null || siteName.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(grafanaTenantDashboardUrl.strip().replace(SITE_NAME_TOKEN, siteName));
    }
}
