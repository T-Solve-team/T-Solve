package vn.tsolve.project.service.impl;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.project.dto.PersonDepartment;
import vn.tsolve.project.repository.PersonDepartmentRepository;
import vn.tsolve.project.service.ProjectPeople;

/**
 * Adapter for {@link ProjectPeople} over identity's {@link ProjectRoles} and the local account-department lookup.
 * Design W2's {@code @ConditionalOnMissingBean} stand-in is superseded because {@link ProjectRoles} now exists.
 */
@Service
@Transactional(readOnly = true)
public class MembershipProjectPeople implements ProjectPeople {
    private final ProjectRoles projectRoles;
    private final PersonDepartmentRepository personDepartments;

    public MembershipProjectPeople(ProjectRoles projectRoles, PersonDepartmentRepository personDepartments) {
        this.projectRoles = projectRoles;
        this.personDepartments = personDepartments;
    }

    @Override
    public Set<UUID> projectManagers(UUID projectId) {
        return projectRoles.projectManagers(projectId);
    }

    @Override
    public Set<UUID> resolvers(UUID projectId) {
        return projectRoles.resolvers(projectId);
    }

    @Override
    public boolean isProjectManager(UUID accountId, UUID projectId) {
        return projectRoles.isProjectManager(accountId, projectId);
    }

    @Override
    public Optional<PersonDepartment> departmentOf(UUID accountId) {
        if (accountId == null) {
            return Optional.empty();
        }
        return personDepartments.findByAccountId(accountId);
    }
}
