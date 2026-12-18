package vn.tsolve.identity.service;

import java.util.UUID;
import vn.tsolve.identity.dto.JiraSyncOutcomes;

/** Read-only port for the platform's Workspace gauges (AC-013.23); it binds the Workspace itself and throws on a failed read. */
public interface JiraSyncOutcomeReader {

    JiraSyncOutcomes latestOutcomes(UUID workspaceId);
}
