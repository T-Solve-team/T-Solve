package vn.tsolve.project.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;

/**
 * Ticket-review {@link NeedsUpdateThresholds} bean delegating to {@link ProjectAssistPorts} because both
 * {@code AutoCloseSettings} and {@code NeedsUpdateThresholds} declare {@code of(UUID)} with different return types.
 */
@Service
public class ProjectNeedsUpdateThresholds implements NeedsUpdateThresholds {
    private final ProjectAssistPorts ports;

    public ProjectNeedsUpdateThresholds(ProjectAssistPorts ports) {
        this.ports = ports;
    }

    @Override
    public ProjectThresholds of(UUID projectId) {
        return ports.needsUpdateThresholds(projectId);
    }
}
