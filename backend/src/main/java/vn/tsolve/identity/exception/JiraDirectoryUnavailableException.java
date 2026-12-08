package vn.tsolve.identity.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

public class JiraDirectoryUnavailableException extends MessageCodeException {
    private final Integer jiraStatusCode;

    public JiraDirectoryUnavailableException() {
        this(null);
    }

    public JiraDirectoryUnavailableException(Integer jiraStatusCode) {
        super(HttpStatus.SERVICE_UNAVAILABLE, "MSG06", Map.of());
        this.jiraStatusCode = jiraStatusCode;
    }

    public Integer jiraStatusCode() {
        return jiraStatusCode;
    }
}
