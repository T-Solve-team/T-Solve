package vn.tsolve.project.service;

import java.util.UUID;
import vn.tsolve.project.dto.ProjectSyncOutcomes;

/**
 * Read-only port for the platform's Workspace gauges (AC-015.9); it binds the Workspace itself and throws on a failed
 * read (AC-015.11).
 */
public interface ProjectSyncOutcomeReader {

    ProjectSyncOutcomes latestOutcomes(UUID workspaceId);
}
