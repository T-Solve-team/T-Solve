package vn.tsolve.wiki.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/**
 * Confluence gave no usable answer: MSG50 (502, AC-009.3). The error code is the one AC-009.13 shows; the message holds
 * only that code and an HTTP status, never the account, the token or page content (AC-009.1, AC-009.14).
 */
public class ConfluenceException extends MessageCodeException {
    private final String errorCode;
    private final int httpStatus;

    public ConfluenceException(String errorCode, int httpStatus) {
        super(HttpStatus.BAD_GATEWAY, "MSG50", Map.of("error_message", errorCode));
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
    }

    public String getErrorCode() {
        return errorCode;
    }

    /** The HTTP status Confluence answered, or 0 when it did not answer. */
    public int getHttpStatus() {
        return httpStatus;
    }
}
