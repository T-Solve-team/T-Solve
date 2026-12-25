package vn.tsolve.identity.service;

import java.util.UUID;

/** Read-only port for the platform's Workspace gauges (AC-013.26); it binds the Workspace itself and throws on a failed read. */
public interface JiraConnectionReader {

    boolean isConnected(UUID workspaceId);
}
