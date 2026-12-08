package vn.tsolve.identity.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("tsolve.identity.jira-sync")
public record JiraSyncProperties(int intervalMinutes) {
    public JiraSyncProperties {
        if (intervalMinutes < 5) {
            throw new IllegalArgumentException("IDENTITY_JIRA_SYNC_INTERVAL_MINUTES must be at least 5");
        }
    }

    public Duration interval() {
        return Duration.ofMinutes(intervalMinutes);
    }
}
