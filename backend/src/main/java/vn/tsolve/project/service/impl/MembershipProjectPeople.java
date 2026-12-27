package vn.tsolve.project.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.dto.PersonDepartments;
import vn.tsolve.project.repository.PersonDepartmentsRepository;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.service.ProjectPeople;

/**
 * Adapter for {@link ProjectPeople} over identity's {@link ProjectRoles} and the local account-department lookup.
 * Design W2's {@code @ConditionalOnMissingBean} stand-in is superseded because {@link ProjectRoles} now exists.
 */
@Service
@Transactional(readOnly = true)
public class MembershipProjectPeople implements ProjectPeople {
    private final ProjectRoles projectRoles;
    private final PersonDepartmentsRepository personDepartments;
    private final ProjectMemberRepository members;

    public MembershipProjectPeople(
            ProjectRoles projectRoles, PersonDepartmentsRepository personDepartments, ProjectMemberRepository members) {
        this.projectRoles = projectRoles;
        this.personDepartments = personDepartments;
        this.members = members;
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
    public Optional<PersonDepartments> departmentsOf(UUID accountId) {
        if (accountId == null) {
            return Optional.empty();
        }
        return personDepartments.findByAccountId(accountId);
    }

    @Override
    public List<OwnProject> ownProjects(UUID accountId) {
        return members.activeProjectsOf(accountId).stream()
                .filter(project -> projectRoles.isResolver(accountId, project.projectId())
                        || projectRoles.isProjectManager(accountId, project.projectId()))
                .toList();
    }
}
