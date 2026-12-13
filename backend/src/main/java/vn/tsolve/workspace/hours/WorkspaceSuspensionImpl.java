package vn.tsolve.workspace.hours;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.workspace.service.impl.BoundWorkspace;

/**
 * The bound Workspace's Suspended state from the platform catalog (STORY-018, WH8). Unknown or unreadable counts as
 * suspended, so waiting work pauses rather than runs for a Workspace that may be off (AC-018.10, AC-018.11).
 */
@Service
public class WorkspaceSuspensionImpl implements WorkspaceSuspension {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceSuspensionImpl.class);

    private final BoundWorkspace bound;
    private final ObjectProvider<WorkspaceCatalog> catalogs;

    // The catalog bean exists only with the platform registry; without it the state cannot be read (AC-018.11).
    public WorkspaceSuspensionImpl(BoundWorkspace bound, ObjectProvider<WorkspaceCatalog> catalogs) {
        this.bound = bound;
        this.catalogs = catalogs;
    }

    @Override
    public boolean isSuspended() {
        UUID workspaceId = bound.id();
        WorkspaceCatalog catalog = catalogs.getIfAvailable();
        if (catalog == null) {
            log.error("No platform catalog; counted as suspended for workspace {}", workspaceId);
            return true;
        }
        try {
            return catalog.findById(workspaceId)
                    .map(workspace -> workspace.status() != WorkspaceStatus.ACTIVE)
                    .orElse(true);
        } catch (RuntimeException failure) {
            // WH-E13: the id only; the failure may carry connection details.
            log.error("The Suspended state could not be read; counted as suspended for workspace {}", workspaceId);
            return true;
        }
    }
}
