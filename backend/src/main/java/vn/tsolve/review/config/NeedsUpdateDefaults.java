package vn.tsolve.review.config;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Environment defaults for automatic Needs update signals, validated at start-up (STORY-017, AC-017.5, D-R3).
 */
@Component
public class NeedsUpdateDefaults {

    public static final String HELPFUL_RATE_VAR = "REVIEW_NEEDS_UPDATE_HELPFUL_RATE";
    public static final String MIN_RATINGS_VAR = "REVIEW_NEEDS_UPDATE_MIN_RATINGS";
    public static final String WRONG_MARKS_VAR = "REVIEW_NEEDS_UPDATE_WRONG_MARKS";
    public static final String WRONG_DAYS_VAR = "REVIEW_NEEDS_UPDATE_WRONG_DAYS";

    public static final BigDecimal DEFAULT_HELPFUL_RATE = new BigDecimal("0.5");
    public static final int DEFAULT_MIN_RATINGS = 5;
    public static final int DEFAULT_WRONG_MARKS = 2;
    public static final int DEFAULT_WRONG_DAYS = 30;

    private static final String HELPFUL_RATE_PROPERTY = "tsolve.review.needs-update.helpful-rate";
    private static final String MIN_RATINGS_PROPERTY = "tsolve.review.needs-update.min-ratings";
    private static final String WRONG_MARKS_PROPERTY = "tsolve.review.needs-update.wrong-marks";
    private static final String WRONG_DAYS_PROPERTY = "tsolve.review.needs-update.wrong-days";

    private final BigDecimal helpfulRate;
    private final int minRatings;
    private final int wrongMarks;
    private final int wrongDays;

    @Autowired
    public NeedsUpdateDefaults(Environment environment) {
        this(
                parseRate(read(environment, HELPFUL_RATE_PROPERTY, HELPFUL_RATE_VAR), HELPFUL_RATE_VAR),
                parsePositiveInt(
                        read(environment, MIN_RATINGS_PROPERTY, MIN_RATINGS_VAR), MIN_RATINGS_VAR, DEFAULT_MIN_RATINGS),
                parsePositiveInt(
                        read(environment, WRONG_MARKS_PROPERTY, WRONG_MARKS_VAR), WRONG_MARKS_VAR, DEFAULT_WRONG_MARKS),
                parsePositiveInt(
                        read(environment, WRONG_DAYS_PROPERTY, WRONG_DAYS_VAR), WRONG_DAYS_VAR, DEFAULT_WRONG_DAYS));
    }

    public NeedsUpdateDefaults(BigDecimal helpfulRate, int minRatings, int wrongMarks, int wrongDays) {
        this.helpfulRate = helpfulRate;
        this.minRatings = minRatings;
        this.wrongMarks = wrongMarks;
        this.wrongDays = wrongDays;
    }

    public BigDecimal helpfulRate() {
        return helpfulRate;
    }

    public int minRatings() {
        return minRatings;
    }

    public int wrongMarks() {
        return wrongMarks;
    }

    public int wrongDays() {
        return wrongDays;
    }

    private static String read(Environment environment, String propertyKey, String envVar) {
        String value = environment.getProperty(propertyKey);
        if (value != null && !value.isBlank()) {
            return value;
        }
        return environment.getProperty(envVar);
    }

    private static BigDecimal parseRate(String raw, String variable) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_HELPFUL_RATE;
        }
        try {
            BigDecimal rate = new BigDecimal(raw.strip());
            if (rate.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
                throw new IllegalStateException(variable + " must be a number between 0 and 1");
            }
            return rate;
        } catch (NumberFormatException invalid) {
            throw new IllegalStateException(variable + " must be a number between 0 and 1", invalid);
        }
    }

    private static int parsePositiveInt(String raw, String variable, int defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(raw.strip());
            if (parsed < 1) {
                throw new IllegalStateException(variable + " must be a whole number of at least 1");
            }
            return parsed;
        } catch (NumberFormatException invalid) {
            throw new IllegalStateException(variable + " must be a whole number of at least 1", invalid);
        }
    }
}
