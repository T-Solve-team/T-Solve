package vn.tsolve.identity.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

/** An Account to add is not a candidate for the role in the Project (AC-017.4). */
public class NotProjectMemberCandidateException extends BusinessRuleException {
    public NotProjectMemberCandidateException() {
        super("MSG06", Map.of());
    }
}
