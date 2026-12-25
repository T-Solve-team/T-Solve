package vn.tsolve.tracker.exception;

import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/**
 * Failure of an Issue Assist action (STORY-021, STORY-020). Extends {@link MessageCodeException} so
 * {@code GlobalExceptionHandler} maps each {@link Failure} to its HTTP status and SRS MSG code without a module
 * handler. Carries only the failure code and issue key, never a cause or Jira response body (AC-021.7).
 */
public class IssueAssistActionException extends MessageCodeException {

    public enum Failure {
        NOT_FOUND(HttpStatus.NOT_FOUND, "MSG04"),
        REFUSED(HttpStatus.FORBIDDEN, "MSG08"),
        ALREADY_DECIDED(HttpStatus.CONFLICT, "MSG06"),
        LINK_TYPE_MISSING(HttpStatus.CONFLICT, "MSG06"),
        JIRA_REFUSED(HttpStatus.CONFLICT, "MSG06"),
        JIRA_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "MSG06");

        private final HttpStatus status;
        private final String messageCode;

        Failure(HttpStatus status, String messageCode) {
            this.status = status;
            this.messageCode = messageCode;
        }

        public HttpStatus status() {
            return status;
        }

        public String messageCode() {
            return messageCode;
        }
    }

    private final Failure failure;
    private final String issueKey;

    public IssueAssistActionException(Failure failure) {
        this(failure, null);
    }

    public IssueAssistActionException(Failure failure, String issueKey) {
        super(Objects.requireNonNull(failure, "failure").status(), failure.messageCode(), Map.of());
        this.failure = failure;
        this.issueKey = issueKey;
    }

    public Failure getFailure() {
        return failure;
    }

    public String getIssueKey() {
        return issueKey;
    }
}
