package vn.tsolve.review.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Working days before the review due date at which JOB-02 tells the Project Managers (AC-020.4, N4). */
@Component
public class ReviewDeadlineNoticeDays {

    public static final String VAR = "REVIEW_DEADLINE_NOTICE_DAYS";
    public static final int DEFAULT = 1;
    private static final String PROPERTY = "tsolve.review.deadline-notice-days";

    private final int value;

    @Autowired
    public ReviewDeadlineNoticeDays(Environment environment) {
        this.value = parse(environment.getProperty(PROPERTY));
    }

    public int value() {
        return value;
    }

    private static int parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT;
        }
        try {
            int parsed = Integer.parseInt(raw.strip());
            if (parsed >= 1) {
                return parsed;
            }
        } catch (NumberFormatException invalid) {
            // falls through to the same message
        }
        throw new IllegalStateException(VAR + " must be a whole number of at least 1");
    }
}
