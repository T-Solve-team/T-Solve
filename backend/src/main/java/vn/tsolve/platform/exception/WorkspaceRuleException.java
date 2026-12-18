package vn.tsolve.platform.exception;

import vn.tsolve.common.exception.BusinessRuleException;

/**
 * Why a Workspace cannot be created (AC-013.13): the field the Console marks, the SRS message code where the spec gives
 * one, and the rule for the operations script. The rule never holds the refused value.
 */
public class WorkspaceRuleException extends BusinessRuleException {

    private final String code;
    private final String field;
    private final String rule;

    public WorkspaceRuleException(String code, String field, String rule) {
        // BusinessRuleException has no constructor for a field without a code, hence the overrides.
        super(code == null ? rule : code);
        this.code = code;
        this.field = field;
        this.rule = rule;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getField() {
        return field;
    }

    public String getRule() {
        return rule;
    }
}
