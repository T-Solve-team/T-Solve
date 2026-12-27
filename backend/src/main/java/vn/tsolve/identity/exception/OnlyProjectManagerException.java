package vn.tsolve.identity.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

/** The Account to remove is the only Active Project Manager of the Project (AC-017.4). */
public class OnlyProjectManagerException extends BusinessRuleException {
    public OnlyProjectManagerException() {
        super("MSG06", Map.of());
    }
}
