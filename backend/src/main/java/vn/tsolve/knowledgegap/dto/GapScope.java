package vn.tsolve.knowledgegap.dto;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Per-request Knowledge gap visibility and management scope resolved from the session user (AC-003.2). */
public record GapScope(
        UUID accountId,
        Set<UUID> managedDepartmentIds,
        Map<UUID, String> managedDepartmentNames,
        boolean knowledgeManager,
        boolean projectManager) {

    public GapScope {
        Objects.requireNonNull(accountId, "accountId");
        managedDepartmentIds = managedDepartmentIds == null ? Set.of() : Set.copyOf(managedDepartmentIds);
        managedDepartmentNames = managedDepartmentNames == null ? Map.of() : Map.copyOf(managedDepartmentNames);
    }

    public boolean canSee(UUID departmentId, UUID assigneeId) {
        return knowledgeManager
                || accountId.equals(assigneeId)
                || (departmentId != null && managedDepartmentIds.contains(departmentId));
    }

    public boolean canManage(UUID departmentId) {
        return knowledgeManager
                || (projectManager && departmentId != null && managedDepartmentIds.contains(departmentId));
    }

    public boolean canClose(UUID departmentId, UUID assigneeId) {
        return accountId.equals(assigneeId) || canManage(departmentId);
    }
}
