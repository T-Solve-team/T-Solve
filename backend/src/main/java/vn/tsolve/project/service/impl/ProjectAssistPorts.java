package vn.tsolve.project.service.impl;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.triage.dto.AssistSetting;

/**
 * Read-only Issue Assist ports for triage, tracker, ticket-review and the dashboard (STORY-022, design W5, W8, W9).
 * {@code NeedsUpdateThresholds} and triage's {@code AssistSettings} are exposed through
 * {@link ProjectNeedsUpdateThresholds} and {@link ProjectAssistSettings} because Java forbids one class from
 * implementing several {@code of(UUID)} methods with different return types.
 */
@Service
public class ProjectAssistPorts implements AutoCloseSettings, ProjectResolvers {
    static final AutoClose AUTO_CLOSE_OFF = new AutoClose(false, 8, 16);
    static final AssistSetting ASSIST_OFF = new AssistSetting(false, null);

    private final TenantScope tenantScope;
    private final ProjectSettingsRepository settings;
    private final ProjectStateResolver stateResolver;
    private final ProjectPeople people;

    public ProjectAssistPorts(
            TenantScope tenantScope,
            ProjectSettingsRepository settings,
            ProjectStateResolver stateResolver,
            ProjectPeople people) {
        this.tenantScope = tenantScope;
        this.settings = settings;
        this.stateResolver = stateResolver;
        this.people = people;
    }

    @Override
    public AutoClose of(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return AUTO_CLOSE_OFF;
        }
        return settings.findByProjectId(projectId).map(this::toAutoClose).orElse(AUTO_CLOSE_OFF);
    }

    @Override
    public Set<UUID> resolvers(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return Set.of();
        }
        return people.resolvers(projectId);
    }

    @Override
    public Set<UUID> projectManagers(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return Set.of();
        }
        return people.projectManagers(projectId);
    }

    @Override
    public Optional<UUID> defaultResolver(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return Optional.empty();
        }
        return settings.findByProjectId(projectId)
                .map(ProjectSettingsRow::defaultResolverId)
                .filter(resolverId -> people.resolvers(projectId).contains(resolverId));
    }

    ProjectThresholds needsUpdateThresholds(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return ProjectThresholds.EMPTY;
        }
        return settings.findByProjectId(projectId)
                .map(row -> new ProjectThresholds(
                        Optional.ofNullable(row.needsUpdateHelpfulRate()),
                        Optional.ofNullable(row.needsUpdateMinRatings()),
                        Optional.ofNullable(row.needsUpdateWrongMarks()),
                        Optional.ofNullable(row.needsUpdateWrongDays())))
                .orElse(ProjectThresholds.EMPTY);
    }

    AssistSetting assistSetting(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return ASSIST_OFF;
        }
        return settings.findByProjectId(projectId).map(this::toAssistSetting).orElse(ASSIST_OFF);
    }

    Optional<BigDecimal> confidenceThreshold(UUID projectId) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return Optional.empty();
        }
        return settings.findByProjectId(projectId).map(ProjectSettingsRow::confidenceThreshold);
    }

    private AssistSetting toAssistSetting(ProjectSettingsRow row) {
        boolean enabled = row.assistEnabled() && stateResolver.state(row) == ProjectState.ACTIVE;
        BigDecimal threshold = row.confidenceThreshold();
        return new AssistSetting(enabled, threshold == null ? null : threshold.doubleValue());
    }

    private AutoClose toAutoClose(ProjectSettingsRow row) {
        boolean enabled = row.autoCloseEnabled() && stateResolver.state(row) == ProjectState.ACTIVE;
        return new AutoClose(enabled, row.autoCloseReminderHours(), row.autoCloseCloseHours());
    }
}
