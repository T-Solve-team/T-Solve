package vn.tsolve.identity.service;

import java.util.Optional;
import java.util.UUID;

public interface ProjectCategoryDepartments {
    Optional<UUID> departmentOf(String jiraCategoryId);
}
