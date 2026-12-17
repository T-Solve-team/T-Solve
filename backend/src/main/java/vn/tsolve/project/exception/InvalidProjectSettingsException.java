package vn.tsolve.project.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.MessageCodeException;

/** A settings body that cannot be read or lacks a required switch: 400 MSG06 with no field (AC-018.5). */
public class InvalidProjectSettingsException extends MessageCodeException {
    public InvalidProjectSettingsException() {
        super(HttpStatus.BAD_REQUEST, "MSG06", Map.of());
    }
}
