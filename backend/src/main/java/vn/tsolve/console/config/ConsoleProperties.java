package vn.tsolve.console.config;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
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
        @DefaultValue("24h") Duration signupCodeRetention,
        @DefaultValue("3") int progressPollSeconds,
        @DefaultValue("15") int logRetentionDays) {

    /** The placeholder of {@code GRAFANA_TENANT_DASHBOARD_URL} that the Workspace's site name replaces (AC-007.9). */
    public static final String SITE_NAME_TOKEN = "{siteName}";

    public ConsoleProperties {
        // 0 would make the browser read without pause.
        if (progressPollSeconds < 1) {
            throw new IllegalStateException("CONSOLE_PROGRESS_POLL_SECONDS must be at least 1");
        }
        if (logRetentionDays < 1) {
            throw new IllegalStateException("CONSOLE_LOG_RETENTION_DAYS must be at least 1");
        }
        signupFreeEmailDomains = signupFreeEmailDomains == null ? List.of() : List.copyOf(signupFreeEmailDomains);
    }

    @Override
    public String toString() {
        return "ConsoleProperties[redacted]";
    }

    /** A Sign-up approved before this and still in creation is stuck (AC-004.11). */
    public Instant stuckBefore(Instant now) {
        return now.minus(Duration.ofMinutes(signupProvisioningTimeoutMinutes));
    }

    /** The page at {@code path} on the dashboard URL's Grafana; empty without a usable address (AC-011.11). */
    public Optional<String> grafanaPage(String path) {
        if (!hasGrafanaLink()) {
            return Optional.empty();
        }
        try {
            // "{" is illegal in a URI, so the placeholder goes first.
            URI dashboard = URI.create(grafanaTenantDashboardUrl.strip().replace(SITE_NAME_TOKEN, "site"));
            if (dashboard.getScheme() == null || dashboard.getHost() == null) {
                return Optional.empty();
            }
            return Optional.of(dashboard.getScheme() + "://" + dashboard.getRawAuthority() + path);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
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
