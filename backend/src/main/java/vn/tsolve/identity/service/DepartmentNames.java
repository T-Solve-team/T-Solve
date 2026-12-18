package vn.tsolve.identity.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Department names by public id in the bound Workspace, including Deleted Departments (AC-015.11). */
public interface DepartmentNames {

    /** Names of the Departments whose public id is in {@code departmentIds}, whatever their status. */
    Map<UUID, String> names(Set<UUID> departmentIds);
}
