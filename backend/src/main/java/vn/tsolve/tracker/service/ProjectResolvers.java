package vn.tsolve.tracker.service;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ProjectResolvers {

    Set<UUID> resolvers(UUID projectId);

    Set<UUID> projectManagers(UUID projectId);

    Optional<UUID> defaultResolver(UUID projectId);
}
