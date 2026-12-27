package vn.tsolve.common.session.lookup;

import java.util.List;
import java.util.UUID;
import vn.tsolve.common.session.dto.DepartmentRef;

/** Implemented by identity. Returns the own ACTIVE Departments of a Project Manager by name, otherwise empty. */
public interface DepartmentLookup {
    List<DepartmentRef> findDepartments(UUID userId);
}
