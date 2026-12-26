package vn.tsolve.wiki.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** Too many original files are being sent at the same time (AC-002.28). */
public class WikiDownloadLimitException extends MessageCodeException {

    public WikiDownloadLimitException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "MSG06", Map.of());
    }
}
