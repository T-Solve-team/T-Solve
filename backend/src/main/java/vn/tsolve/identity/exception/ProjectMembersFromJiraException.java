package vn.tsolve.identity.exception;

import java.util.Map;
import vn.tsolve.common.exception.BusinessRuleException;

/** A Jira project role is mapped, so only the synchronisation changes the members of a Project (AC-017.4). */
public class ProjectMembersFromJiraException extends BusinessRuleException {
    public ProjectMembersFromJiraException() {
        super("MSG06", Map.of());
    }
}
