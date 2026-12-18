package vn.tsolve.platform.metrics;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code TENANT_METRICS_INTERVAL_MINUTES}: minutes between two measurements of the Workspace gauges. Empty (binds
 * null) means 15; 0 or less refuses start-up.
 */
@ConfigurationProperties("tsolve.metrics")
public record MetricsIntervalProperties(Integer intervalMinutes) {

    private static final int DEFAULT_MINUTES = 15;

    public MetricsIntervalProperties {
        if (intervalMinutes != null && intervalMinutes < 1) {
            throw new IllegalArgumentException("TENANT_METRICS_INTERVAL_MINUTES must be at least 1 (minutes)");
        }
    }

    public Duration interval() {
        return Duration.ofMinutes(intervalMinutes == null ? DEFAULT_MINUTES : intervalMinutes);
    }
}
