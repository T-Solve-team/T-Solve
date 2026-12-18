package vn.tsolve.knowledgegap.service.impl;

import java.util.Objects;

/** Derives a new topic's title from a signal's text: trimmed and capped at 120 Unicode code points (AC-002.3). */
public final class GapTitle {

    public static final int MAX_CODE_POINTS = 120;
    private static final String ELLIPSIS = "\u2026";

    private GapTitle() {}

    public static String of(String text) {
        Objects.requireNonNull(text, "text");
        String trimmed = text.strip();
        int codePoints = trimmed.codePointCount(0, trimmed.length());
        if (codePoints <= MAX_CODE_POINTS) {
            return trimmed;
        }
        int cutIndex = trimmed.offsetByCodePoints(0, MAX_CODE_POINTS - 1);
        return trimmed.substring(0, cutIndex) + ELLIPSIS;
    }
}
