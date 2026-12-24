package vn.tsolve.console.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

public class WorkspaceActionException extends MessageCodeException {
    public WorkspaceActionException(HttpStatus status, Map<String, Object> params) {
        super(status, "MSG06", params);
    }
}
