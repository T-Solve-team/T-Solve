package vn.tsolve.identity.dto;

import java.util.List;

public record JiraMappingResponse(
        List<ProjectRoleMapping> projectRoles, List<GroupMapping> groups, List<CategoryMapping> categories) {

    public JiraMappingResponse {
        projectRoles = List.copyOf(projectRoles);
        groups = List.copyOf(groups);
        categories = List.copyOf(categories);
    }

    public enum ProjectRole {
        PROJECT_MANAGER,
        RESOLVER
    }

    public record ProjectRoleMapping(String jiraRoleId, String jiraRoleName, ProjectRole projectRole) {}

    public record GroupMapping(String jiraGroupId, String jiraGroupName, DepartmentRefResponse department) {}

    public record CategoryMapping(String jiraCategoryId, String jiraCategoryName, DepartmentRefResponse department) {}
}
