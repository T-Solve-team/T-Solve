package vn.tsolve.identity.service;

import java.util.Map;
import java.util.UUID;

/** Dashboard-audit's system-actor write contract for Jira sync. Every write joins the caller's tenant transaction. */
public interface JiraSyncAuditLog {
    String ACTOR = "Jira sync";
    String ACTION = "ROLE_CHANGE";

    /**
     * Writes a ROLE_CHANGE targeting the Account (USER), with actor "Jira sync" (AC-013.12 and AC-013.20).
     * {@code before} and {@code after} hold the source, status, deactivationReason, fullName, roles, departmentId,
     * departmentConflict, memberships (Project UUID to Project role) and jiraAccountId. A new Account has a
     * null {@code before}. The optional {@code warning} holds LAST_ADMIN_REMOVED_FROM_JIRA, by itself for a
     * warning-only event.
     */
    void recordRoleChange(UUID accountId, Map<String, Object> details);

    /**
     * Writes a ROLE_CHANGE targeting JIRA_MAPPING in the bound Workspace, with actor "Jira sync" (AC-012.7).
     * {@code before} and {@code after} each carry the projectRoles, groups and categories lists of the stored mapping.
     */
    void recordMappingChange(Map<String, Object> details);
}
