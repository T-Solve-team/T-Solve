package vn.tsolve.notification.config;

import java.math.BigInteger;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** How long a notification is kept, read and validated at start in every process (notification AC-006.2). */
@Component
public class NotificationRetentionProperties {

    public static final String VARIABLE = "NOTIFICATION_RETENTION_DAYS";
    public static final int DEFAULT_DAYS = 90;

    private static final Pattern WHOLE_NUMBER = Pattern.compile("[0-9]+");

    private final int days;

    public NotificationRetentionProperties(@Value("${" + VARIABLE + ":" + DEFAULT_DAYS + "}") String configured) {
        this.days = days(configured);
    }

    public int days() {
        return days;
    }

    /** A blank value means the default; anything but a whole number of at least 1 stops the start. */
    public static int days(String configured) {
        if (configured == null || configured.isBlank()) {
            return DEFAULT_DAYS;
        }
        String value = configured.strip();
        if (!WHOLE_NUMBER.matcher(value).matches() || new BigInteger(value).signum() == 0) {
            throw new IllegalStateException(VARIABLE + " must be a whole number of at least 1");
        }
        // A larger number is still valid; it keeps everything, so the largest int says the same.
        return new BigInteger(value).min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue();
    }
}
