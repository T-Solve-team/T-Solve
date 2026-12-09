package vn.tsolve.knowledgegap.exception;

import java.util.UUID;

/**
 * Sanitised worker job failure holding only the signal id and cause class name with no cause chain, so signal text,
 * Issue summaries and SQL parameters never reach JobRunr storage (Non-Functional 2, 3; Edge 39).
 */
public class KnowledgeGapGroupingException extends RuntimeException {

    public KnowledgeGapGroupingException(UUID signalId, Throwable cause) {
        super(formatMessage(signalId, cause), null);
    }

    public KnowledgeGapGroupingException(String message) {
        super(message, null);
    }

    private static String formatMessage(UUID signalId, Throwable cause) {
        String causeName = "Unknown";
        if (cause != null) {
            String simple = cause.getClass().getSimpleName();
            causeName = simple.isEmpty() ? cause.getClass().getName() : simple;
        }
        return "Knowledge gap grouping failed for signal " + signalId + " (" + causeName + ")";
    }
}
