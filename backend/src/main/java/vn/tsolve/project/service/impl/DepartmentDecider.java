package vn.tsolve.project.service.impl;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.ProjectCategoryDepartments;
import vn.tsolve.project.dto.PersonDepartment;
import vn.tsolve.project.service.ProjectPeople;

/** Decides a Project's Active Department from its Jira category or Project Managers (AC-015.2). */
@Component
public class DepartmentDecider {
    private final ProjectCategoryDepartments categoryDepartments;
    private final ProjectPeople people;

    public DepartmentDecider(ProjectCategoryDepartments categoryDepartments, ProjectPeople people) {
        this.categoryDepartments = categoryDepartments;
        this.people = people;
    }

    /**
     * Returns the Active Department public UUID for the Project: the mapped category Department when present, else the
     * single Department shared by every Project Manager, or empty when no unique Department applies (AC-015.2).
     */
    public Optional<UUID> decide(UUID projectId, String jiraCategoryId) {
        if (jiraCategoryId != null) {
            Optional<UUID> fromCategory = categoryDepartments.departmentOf(jiraCategoryId);
            if (fromCategory.isPresent()) {
                return fromCategory;
            }
        }
        Set<UUID> managers = people.projectManagers(projectId);
        if (managers.isEmpty()) {
            return Optional.empty();
        }
        UUID sharedDepartment = null;
        for (UUID managerId : managers) {
            UUID departmentId = people.departmentOf(managerId)
                    .map(PersonDepartment::departmentId)
                    .orElse(null);
            if (departmentId == null) {
                return Optional.empty();
            }
            if (sharedDepartment == null) {
                sharedDepartment = departmentId;
            } else if (!sharedDepartment.equals(departmentId)) {
                return Optional.empty();
            }
        }
        return Optional.ofNullable(sharedDepartment);
    }
}
