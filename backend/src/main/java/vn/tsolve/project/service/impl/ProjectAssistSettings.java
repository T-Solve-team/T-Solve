package vn.tsolve.project.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.triage.dto.AssistSetting;
import vn.tsolve.triage.service.AssistSettings;

/**
 * Triage {@link AssistSettings} bean delegating to {@link ProjectAssistPorts}, which cannot implement a second
 * {@code of(UUID)} with a different return type (AC-022.1). It replaces triage's stand-in (AC-022.7).
 */
@Service
public class ProjectAssistSettings implements AssistSettings {
    private final ProjectAssistPorts ports;

    public ProjectAssistSettings(ProjectAssistPorts ports) {
        this.ports = ports;
    }

    @Override
    public AssistSetting of(UUID projectId) {
        return ports.assistSetting(projectId);
    }
}
