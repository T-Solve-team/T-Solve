package vn.tsolve.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Default source threshold and the separate threshold for similar open issues. */
@ConfigurationProperties(prefix = "tsolve.triage")
public record TriageProperties(
        @DefaultValue("0.7") double minSimilarity,
        @DefaultValue("0.85") double duplicateSimilarity) {

    public TriageProperties(double minSimilarity) {
        this(minSimilarity, 0.85);
    }

    @ConstructorBinding
    public TriageProperties {
        // Written so that NaN fails too; a failed binding stops the application starting.
        if (!(minSimilarity >= 0 && minSimilarity <= 1)) {
            throw new IllegalArgumentException("tsolve.triage.min-similarity must be a number from 0 to 1");
        }
        if (!(duplicateSimilarity >= 0 && duplicateSimilarity <= 1)) {
            throw new IllegalArgumentException("tsolve.triage.duplicate-similarity must be a number from 0 to 1");
        }
    }
}
