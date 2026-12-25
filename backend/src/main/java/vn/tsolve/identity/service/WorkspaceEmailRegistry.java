package vn.tsolve.identity.service;

import java.util.UUID;

/** One email belongs to one Workspace (AC-005.16). A claim is never released. */
public interface WorkspaceEmailRegistry {
    /** False when another Workspace holds the email. */
    boolean claim(UUID workspaceId, String email);
}
