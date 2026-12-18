package vn.tsolve.knowledgegap.service.impl;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.knowledgegap.dto.GapScope;

/** Resolves a signed-in user's Knowledge gap visibility and management scope from session roles and memberships. */
@Component
public class GapScopeResolver {

    private final ProjectMembershipLookup membershipLookup;

    public GapScopeResolver(ProjectMembershipLookup membershipLookup) {
        this.membershipLookup = membershipLookup;
    }

    public GapScope resolve(TSolveUser user) {
        Objects.requireNonNull(user, "user");
        boolean knowledgeManager = user.roles().contains(Role.KNOWLEDGE_MANAGER);
        boolean projectManager = user.roles().contains(Role.PROJECT_MANAGER);

        Set<UUID> managedDepartmentIds = new LinkedHashSet<>();
        Map<UUID, String> managedDepartmentNames = new LinkedHashMap<>();
        List<ProjectMembership> memberships = membershipLookup.findProjects(user.id());
        if (memberships != null) {
            for (ProjectMembership membership : memberships) {
                if (membership.roleInProject() == ProjectRole.PROJECT_MANAGER && membership.departmentId() != null) {
                    managedDepartmentIds.add(membership.departmentId());
                    if (membership.departmentName() != null) {
                        managedDepartmentNames.putIfAbsent(membership.departmentId(), membership.departmentName());
                    }
                }
            }
        }

        return new GapScope(user.id(), managedDepartmentIds, managedDepartmentNames, knowledgeManager, projectManager);
    }
}
