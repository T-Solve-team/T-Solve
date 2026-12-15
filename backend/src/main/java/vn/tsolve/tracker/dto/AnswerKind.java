package vn.tsolve.tracker.dto;

import java.util.Arrays;
import java.util.Optional;

/**
 * The Reporter's answer to the Automatic comment (AC-017.1, AC-017.2). {@code suggestion_result.reporter_answer} keeps
 * the values dashboard-audit and triage already read: Solved is stored as {@code YES}, Not solved as {@code NO}.
 */
public enum AnswerKind {
    SOLVED("YES"),
    NOT_SOLVED("NO");

    private final String storedAnswer;

    AnswerKind(String storedAnswer) {
        this.storedAnswer = storedAnswer;
    }

    /** The value written to {@code suggestion_result.reporter_answer}. */
    public String storedAnswer() {
        return storedAnswer;
    }

    /** The kind for a stored {@code reporter_answer}; empty for null or an unknown value. */
    public static Optional<AnswerKind> fromStoredAnswer(String storedAnswer) {
        return Arrays.stream(values())
                .filter(kind -> kind.storedAnswer.equals(storedAnswer))
                .findFirst();
    }
}
