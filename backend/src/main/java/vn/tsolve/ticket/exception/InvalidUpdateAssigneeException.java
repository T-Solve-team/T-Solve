package vn.tsolve.ticket.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** The chosen update assignee is not allowed by D-R6 (STORY-018, AC-018.3, MSG06). */
public class InvalidUpdateAssigneeException extends MessageCodeException {

    public InvalidUpdateAssigneeException() {
        super(HttpStatus.BAD_REQUEST, "MSG06", Map.of());
    }
}
