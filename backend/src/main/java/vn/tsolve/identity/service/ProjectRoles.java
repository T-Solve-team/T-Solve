package vn.tsolve.identity.service;

import java.util.Set;
import java.util.UUID;

/** Active Account roles by Project public ID within the bound Workspace. */
public interface ProjectRoles {
    Set<UUID> projectManagers(UUID projectId);

    Set<UUID> resolvers(UUID projectId);

    boolean isProjectManager(UUID accountId, UUID projectId);

    boolean isResolver(UUID accountId, UUID projectId);
}
