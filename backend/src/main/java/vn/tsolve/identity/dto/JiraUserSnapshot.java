package vn.tsolve.identity.dto;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record JiraUserSnapshot(
        JiraMappingResponse mapping,
        List<ActiveJiraProject> projects,
        List<User> users,
        List<SkippedUser> skippedUsers,
        Map<String, Set<String>> groupMembers,
        Map<UUID, Map<String, Set<String>>> projectRoleMembers) {

    public JiraUserSnapshot {
        projects = List.copyOf(projects);
        users = List.copyOf(users);
        skippedUsers = List.copyOf(skippedUsers);
        groupMembers = copyMembers(groupMembers);
        Map<UUID, Map<String, Set<String>>> projectsCopy = new HashMap<>();
        projectRoleMembers.forEach((id, roles) -> projectsCopy.put(id, copyMembers(roles)));
        projectRoleMembers = Map.copyOf(projectsCopy);
    }

    private static Map<String, Set<String>> copyMembers(Map<String, Set<String>> members) {
        Map<String, Set<String>> copy = new HashMap<>();
        members.forEach((id, accounts) -> copy.put(id, Set.copyOf(accounts)));
        return Map.copyOf(copy);
    }

    public record User(String accountId, String displayName, String email) {}

    public record SkippedUser(String displayName, SkipReason reason) {}

    public enum SkipReason {
        NOT_A_PERSON,
        INACTIVE,
        EMAIL_HIDDEN,
        OUTSIDE_DOMAIN,
        OTHER_WORKSPACE,
        IDENTITY_CONFLICT
    }
}
