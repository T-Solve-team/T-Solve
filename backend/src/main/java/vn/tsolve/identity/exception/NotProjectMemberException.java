package vn.tsolve.identity.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

/** The Account to remove is not a member of the Project (AC-017.4). */
public class NotProjectMemberException extends BusinessRuleException {
    public NotProjectMemberException() {
        super("MSG06", Map.of());
    }
}
