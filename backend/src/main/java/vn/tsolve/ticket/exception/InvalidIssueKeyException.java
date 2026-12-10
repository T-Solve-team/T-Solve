package vn.tsolve.ticket.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** The issue key of a Solution use is missing, blank or longer than its column (STORY-014, AC-014.1, MSG06). */
public class InvalidIssueKeyException extends MessageCodeException {

    public InvalidIssueKeyException() {
        super(HttpStatus.BAD_REQUEST, "MSG06", Map.of());
    }
}
