package vn.tsolve.project.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import vn.tsolve.common.session.dto.DepartmentRef;

/** The Departments that several people have in common (AC-015.2, AC-015.6). */
final class SharedDepartments {
    private SharedDepartments() {}

    /** Empty when there is nobody, when one person has no Department, or when they share none. */
    static Set<UUID> of(List<List<DepartmentRef>> people) {
        Set<UUID> shared = null;
        for (List<DepartmentRef> departments : people) {
            Set<UUID> ids =
                    departments.stream().map(DepartmentRef::departmentId).collect(Collectors.toSet());
            if (shared == null) {
                shared = new HashSet<>(ids);
            } else {
                shared.retainAll(ids);
            }
        }
        return shared == null ? Set.of() : shared;
    }
}
