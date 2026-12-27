package vn.tsolve.tracker.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** A refused or failed My Tickets request (STORY-024); carries no Jira response body. */
public class MyTicketsException extends MessageCodeException {

    public enum Failure {
        NOT_OWN_PROJECT(HttpStatus.FORBIDDEN, "MSG08"),
        NEEDS_INPUT(HttpStatus.CONFLICT, "MSG_NEW_MT_3"),
        NOT_ASSIGNEE(HttpStatus.CONFLICT, "MSG_NEW_MT_4"),
        REFUSED(HttpStatus.CONFLICT, "MSG_NEW_MT_5"),
        UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "MSG06");

        private final HttpStatus status;
        private final String code;

        Failure(HttpStatus status, String code) {
            this.status = status;
            this.code = code;
        }
    }

    private final Failure failure;

    public MyTicketsException(Failure failure, String issueKey) {
        super(failure.status, failure.code, issueKey == null ? Map.of() : Map.of("issue_key", issueKey));
        this.failure = failure;
    }

    public Failure getFailure() {
        return failure;
    }
}
