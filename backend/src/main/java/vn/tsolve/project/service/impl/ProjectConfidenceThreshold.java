package vn.tsolve.project.service.impl;

import java.util.OptionalDouble;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.analytics.service.port.AssistSettings;

/** The Project's stored confidence threshold for the Knowledge Dashboard; empty = Workspace default (AC-022.1). */
@Service
public class ProjectConfidenceThreshold implements AssistSettings {
    private final ProjectAssistPorts ports;

    public ProjectConfidenceThreshold(ProjectAssistPorts ports) {
        this.ports = ports;
    }

    @Override
    public OptionalDouble confidenceThreshold(UUID projectId) {
        return ports.confidenceThreshold(projectId)
                .map(threshold -> OptionalDouble.of(threshold.doubleValue()))
                .orElseGet(OptionalDouble::empty);
    }
}
