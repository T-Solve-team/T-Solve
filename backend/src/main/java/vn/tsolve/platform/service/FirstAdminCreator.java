package vn.tsolve.platform.service;

import java.util.UUID;

/** Port implemented by {@code identity} to create the first Admin Account inside a newly provisioned Workspace. */
public interface FirstAdminCreator {

    UUID createFirstAdmin(UUID workspaceId, String email);
}
