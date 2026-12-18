package vn.tsolve.review.dto;

import java.math.BigDecimal;

/** The environment defaults of the automatic Needs update signals (STORY-017, D-R3), as other modules read them. */
public record NeedsUpdateDefaultValues(BigDecimal helpfulRate, int minRatings, int wrongMarks, int wrongDays) {}
