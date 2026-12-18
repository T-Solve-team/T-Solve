package vn.tsolve.notification.service;

/** Helpers for senders that build the text of a notification. */
public final class NotificationTexts {

    /** The longest text {@code NotificationService.notify} accepts (AC-001.5). */
    static final int MAX_LENGTH = 1000;

    private static final String ELLIPSIS = "…";

    private NotificationTexts() {}

    /** The text unchanged when it fits {@code NotificationService.notify}; otherwise cut at a word boundary with "…". */
    public static String fit(String text) {
        if (text == null || text.length() <= MAX_LENGTH) {
            return text;
        }
        int limit = MAX_LENGTH - ELLIPSIS.length();
        if (Character.isHighSurrogate(text.charAt(limit - 1))) {
            limit--;
        }
        int boundary = limit;
        while (boundary > 0 && !Character.isWhitespace(text.charAt(boundary))) {
            boundary--;
        }
        String body = boundary > 0 ? text.substring(0, boundary) : text.substring(0, limit);
        return body.stripTrailing() + ELLIPSIS;
    }
}
