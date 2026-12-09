package vn.tsolve.knowledgegap.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

/** Answered with 409 MSG_NEW_KG_2 when an action requires an open Knowledge gap (AC-004.7, AC-005.4). */
public class KnowledgeGapClosedException extends BusinessRuleException {

    public KnowledgeGapClosedException() {
        super("MSG_NEW_KG_2", Map.of());
    }
}
