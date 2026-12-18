package vn.tsolve.identity.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
import vn.tsolve.identity.dto.JiraMappingResponse;

public interface JiraDirectoryReader {
    Options readOptions();

    SnapshotRead openSnapshotRead();

    interface SnapshotRead {
        DirectorySnapshot read(JiraMappingResponse mapping, List<ActiveJiraProject> projects);
    }

    record Options(List<Option> projectRoles, List<Option> groups, List<Option> categories) {}

    record DirectorySnapshot(
            List<DirectoryUser> users,
            Map<String, Set<String>> groupMembers,
            Map<UUID, Map<String, Set<String>>> projectRoleMembers) {}

    record DirectoryUser(String accountId, String accountType, boolean active, String displayName, String email) {}
}
