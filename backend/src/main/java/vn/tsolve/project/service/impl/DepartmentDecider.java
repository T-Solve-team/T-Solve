package vn.tsolve.project.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.ProjectCategoryDepartments;
import vn.tsolve.project.dto.PersonDepartments;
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
     * only Department shared by every Project Manager, or empty when they share none or more than one (AC-015.2).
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
        Set<UUID> shared = SharedDepartments.of(managers.stream()
                .map(managerId -> people.departmentsOf(managerId)
                        .map(PersonDepartments::departments)
                        .orElse(List.of()))
                .toList());
        return shared.size() == 1 ? Optional.of(shared.iterator().next()) : Optional.empty();
    }
}
