package vn.tsolve.analytics.service.impl;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.analytics.exception.InvalidDashboardFilterException;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;

/** Null departments means the whole Workspace; projectId is always a public id. */
public record DashboardScope(Set<Long> departments, UUID projectId, Set<Long> ownDepartments) {
    public static DashboardScope resolve(
            TSolveUser user, String departmentId, String projectId, DashboardRepository repository) {
        UUID departmentPublicId = parseId(departmentId);
        UUID projectPublicId = parseId(projectId);
        if (user.roles().contains(Role.ADMIN)) {
            var department = departmentPublicId == null
                    ? null
                    : repository
                            .findDepartment(departmentPublicId)
                            .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
            var project = projectPublicId == null
                    ? null
                    : repository
                            .findProject(projectPublicId)
                            .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
            if (department != null && project != null && project.departmentId() != department.id()) {
                throw new InvalidDashboardFilterException("MSG06");
            }
            return new DashboardScope(department == null ? null : Set.of(department.id()), projectPublicId, null);
        }
        // A Project Manager gets 403 for an unknown id too, so the answer never tells whether another
        // Department's id exists (AC-004.5, AC-004.7).
        Set<Long> userDepartments = repository.findUserDepartments(user.id());
        Set<Long> ownDepartments =
                userDepartments.isEmpty() ? repository.findManagedDepartments(user.id()) : userDepartments;
        if (ownDepartments.isEmpty()) {
            throw new AccessDeniedException("MSG08");
        }
        Set<Long> departments = ownDepartments;
        if (departmentPublicId != null) {
            var department = repository
                    .findDepartment(departmentPublicId)
                    .filter(d -> ownDepartments.contains(d.id()))
                    .orElseThrow(() -> new AccessDeniedException("MSG08"));
            departments = Set.of(department.id());
        }
        if (projectPublicId != null) {
            var project = repository
                    .findProject(projectPublicId)
                    .filter(p -> ownDepartments.contains(p.departmentId()))
                    .orElseThrow(() -> new AccessDeniedException("MSG08"));
            if (!departments.contains(project.departmentId())) {
                throw new InvalidDashboardFilterException("MSG06");
            }
        }
        return new DashboardScope(departments, projectPublicId, ownDepartments);
    }

    private static UUID parseId(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            UUID id = UUID.fromString(raw);
            if (!id.toString().equalsIgnoreCase(raw)) {
                throw new InvalidDashboardFilterException("MSG06");
            }
            return id;
        } catch (IllegalArgumentException invalid) {
            throw new InvalidDashboardFilterException("MSG06");
        }
    }
}
