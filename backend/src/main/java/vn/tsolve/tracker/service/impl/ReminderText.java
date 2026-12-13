package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Formats the automatic reminder comment naming the close time in the Workspace's time zone (AC-018.1, OD11).
 */
final class ReminderText {

    static final String PREFIX = "T-Solve reminder:";

    private static final DateTimeFormatter CLOSE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH);

    private ReminderText() {}

    static String format(Instant closeAt, ZoneId timeZone) {
        if (closeAt == null) {
            throw new IllegalArgumentException("Close time is required");
        }
        if (timeZone == null) {
            throw new IllegalArgumentException("Time zone is required");
        }
        String formattedCloseTime = CLOSE_TIME_FORMAT.format(closeAt.atZone(timeZone)) + " (" + timeZone.getId() + ")";
        return PREFIX
                + " we have not heard back about the suggestion above. If there is no answer, this issue will be"
                + " closed on "
                + formattedCloseTime
                + ". Please answer with one of the links in the T-Solve comment above, or add a comment here.";
    }

    static List<String> paragraphs(Instant closeAt, ZoneId timeZone) {
        return List.of(format(closeAt, timeZone));
    }
}
