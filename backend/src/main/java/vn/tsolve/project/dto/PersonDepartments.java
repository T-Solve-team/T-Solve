package vn.tsolve.project.dto;

import java.util.List;
import java.util.UUID;
import vn.tsolve.common.session.dto.DepartmentRef;

/** An account with its own Active Departments by name; none when it belongs to no Active Department (AC-015.2, AC-015.6). */
public record PersonDepartments(UUID accountId, String fullName, List<DepartmentRef> departments) {
    public PersonDepartments {
        departments = departments == null ? List.of() : List.copyOf(departments);
    }
}
