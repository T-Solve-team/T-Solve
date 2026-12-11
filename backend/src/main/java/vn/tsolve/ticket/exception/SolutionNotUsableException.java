package vn.tsolve.ticket.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

public class SolutionNotUsableException extends BusinessRuleException {

    public SolutionNotUsableException() {
        super("MSG06", Map.of());
    }
}
