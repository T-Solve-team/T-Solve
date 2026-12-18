package vn.tsolve.review.dto;

import java.math.BigDecimal;
import java.util.Optional;

/** Per-Project Needs update thresholds; each absent field falls back to the environment default (STORY-017, D-R3). */
public record ProjectThresholds(
        Optional<BigDecimal> helpfulRate,
        Optional<Integer> minRatings,
        Optional<Integer> wrongMarks,
        Optional<Integer> wrongDays) {

    public static final ProjectThresholds EMPTY =
            new ProjectThresholds(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public ProjectThresholds {
        helpfulRate = helpfulRate == null ? Optional.empty() : helpfulRate;
        minRatings = minRatings == null ? Optional.empty() : minRatings;
        wrongMarks = wrongMarks == null ? Optional.empty() : wrongMarks;
        wrongDays = wrongDays == null ? Optional.empty() : wrongDays;
    }
}
