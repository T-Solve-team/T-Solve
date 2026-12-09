package vn.tsolve.knowledgegap.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Thresholds for Knowledge gap topic grouping and reopening (AC-002.8, AC-006.6). */
@Validated
@ConfigurationProperties(prefix = "tsolve.knowledge-gap")
public record KnowledgeGapProperties(
        @DefaultValue("0.8") @DecimalMin("0") @DecimalMax("1")
        double joinSimilarity,

        @DefaultValue("3") @Min(1) int reopenSignals,
        @DefaultValue("14") @Min(1) int reopenDays) {

    public KnowledgeGapProperties {
        if (!Double.isFinite(joinSimilarity)) {
            throw new IllegalArgumentException("tsolve.knowledge-gap.join-similarity must be a number from 0 to 1");
        }
    }
}
