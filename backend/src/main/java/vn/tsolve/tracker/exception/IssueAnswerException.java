package vn.tsolve.tracker.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** An answer error (STORY-010, STORY-017). Never includes a token or reason text. */
public class IssueAnswerException extends MessageCodeException {

    private static final String MSG06 = "MSG06";

    private IssueAnswerException(HttpStatus status, String code, String field) {
        super(status, code, Map.of(), field);
    }

    /** Unknown, malformed or other Workspace's token (AC-017.4, AC-017.5, edge rows 114, 115). */
    public static IssueAnswerException notFound() {
        return new IssueAnswerException(HttpStatus.NOT_FOUND, MSG06, null);
    }

    /** Jira could not be read before the answer was recorded; opening the link again works (edge row 111). */
    public static IssueAnswerException unavailable() {
        return new IssueAnswerException(HttpStatus.SERVICE_UNAVAILABLE, MSG06, null);
    }

    public static IssueAnswerException notReporter() {
        return new IssueAnswerException(HttpStatus.FORBIDDEN, "MSG08", null);
    }

    /** An unavailable panel answer or a reason that cannot be added (edge row 116). */
    public static IssueAnswerException conflict() {
        return new IssueAnswerException(HttpStatus.CONFLICT, MSG06, null);
    }

    /** A reason that is empty (MSG01) or longer than 500 characters (MSG02) (AC-017.3). */
    public static IssueAnswerException invalidReason(String code) {
        return new IssueAnswerException(HttpStatus.BAD_REQUEST, code, "text");
    }
}
