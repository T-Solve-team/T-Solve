package vn.tsolve.knowledgegap.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface GapDepartmentNames {
    /** Department names by public id in the bound Workspace, including Deleted Departments when supported. */
    Map<UUID, String> names(Set<UUID> departmentIds);
}
