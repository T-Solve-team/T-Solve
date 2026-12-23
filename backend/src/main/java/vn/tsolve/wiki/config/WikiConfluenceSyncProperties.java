package vn.tsolve.wiki.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** AC-009.5: minutes between synchronisations of a linked Space; the application does not start below 15. */
@ConfigurationProperties("tsolve.wiki.confluence")
public record WikiConfluenceSyncProperties(int syncIntervalMinutes) {
    public WikiConfluenceSyncProperties {
        if (syncIntervalMinutes < 15) {
            throw new IllegalArgumentException("WIKI_CONFLUENCE_SYNC_INTERVAL must be a whole number of at least 15");
        }
    }

    public Duration interval() {
        return Duration.ofMinutes(syncIntervalMinutes);
    }
}
