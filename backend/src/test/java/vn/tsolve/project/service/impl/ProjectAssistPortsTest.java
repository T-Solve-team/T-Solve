package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.ProjectResolvers;

@ExtendWith(MockitoExtension.class)
class ProjectAssistPortsTest {
    private static final UUID WORKSPACE = new UUID(542, 1);
    private static final UUID PROJECT = new UUID(542, 100);
    private static final UUID UNKNOWN_PROJECT = new UUID(542, 999);
    private static final UUID DEPT = new UUID(542, 10);
    private static final UUID RESOLVER_A = new UUID(542, 21);
    private static final UUID RESOLVER_B = new UUID(542, 22);
    private static final UUID PM_A = new UUID(542, 31);

    @Mock
    private TenantScope tenantScope;

    @Mock
    private ProjectSettingsRepository settings;

    @Mock
    private ProjectStateResolver stateResolver;

    @Mock
    private ProjectPeople people;

    private AutoCloseSettings autoCloseSettings;
    private ProjectResolvers projectResolvers;
    private NeedsUpdateThresholds needsUpdateThresholds;

    @BeforeEach
    void setUp() {
        ProjectAssistPorts ports = new ProjectAssistPorts(tenantScope, settings, stateResolver, people);
        autoCloseSettings = ports;
        projectResolvers = ports;
        needsUpdateThresholds = new ProjectNeedsUpdateThresholds(ports);
    }

    @Test
    void returnsAutoCloseEnabledWhenActiveAndSwitchOn_AC_022_2_AC_022_6() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, true, 4, 12, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(stateResolver.state(row)).willReturn(ProjectState.ACTIVE);

        assertThat(autoCloseSettings.of(PROJECT)).isEqualTo(new AutoClose(true, 4, 12));
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(people);
    }

    @Test
    void returnsAutoCloseOffWithRowHoursWhenSwitchIsOff_AC_022_2() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 6, 10, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));

        assertThat(autoCloseSettings.of(PROJECT)).isEqualTo(new AutoClose(false, 6, 10));
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(stateResolver, people);
    }

    @Test
    void returnsAutoCloseOffWhenWaitingToComplete_AC_022_2_AC_015_7_W_E5() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, null, true, 4, 12, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(stateResolver.state(row)).willReturn(ProjectState.WAITING_TO_COMPLETE);

        assertThat(autoCloseSettings.of(PROJECT)).isEqualTo(new AutoClose(false, 4, 12));
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
    }

    @Test
    void returnsAutoCloseOffWhenRemoved_AC_022_2_AC_015_7() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.REMOVED, DEPT, true, 4, 12, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(stateResolver.state(row)).willReturn(ProjectState.REMOVED);

        assertThat(autoCloseSettings.of(PROJECT)).isEqualTo(new AutoClose(false, 4, 12));
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
    }

    @Test
    void delegatesResolversAndProjectManagersToProjectPeople_AC_022_3() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        given(people.resolvers(PROJECT)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_A));

        assertThat(projectResolvers.resolvers(PROJECT)).containsExactlyInAnyOrder(RESOLVER_A, RESOLVER_B);
        assertThat(projectResolvers.projectManagers(PROJECT)).containsExactly(PM_A);
        verifyNoInteractions(settings, stateResolver);
    }

    @Test
    void returnsStoredDefaultResolverWhileStillAResolver_AC_022_3_AC_022_6() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, RESOLVER_A, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(people.resolvers(PROJECT)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));

        assertThat(projectResolvers.defaultResolver(PROJECT)).contains(RESOLVER_A);
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(stateResolver);
    }

    @Test
    void returnsEmptyDefaultResolverWhenNotSet_AC_022_3() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));

        assertThat(projectResolvers.defaultResolver(PROJECT)).isEmpty();
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(people, stateResolver);
    }

    @Test
    void returnsEmptyDefaultResolverWhenNoLongerAResolver_AC_020_5_AC_022_3() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, RESOLVER_A, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(people.resolvers(PROJECT)).willReturn(Set.of(RESOLVER_B));

        assertThat(projectResolvers.defaultResolver(PROJECT)).isEmpty();
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(stateResolver);
    }

    @Test
    void returnsAllConfiguredNeedsUpdateThresholds_AC_022_4_AC_022_6() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        BigDecimal rate = new BigDecimal("0.65");
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, rate, 10, 3, 14);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));

        ProjectThresholds expected =
                new ProjectThresholds(Optional.of(rate), Optional.of(10), Optional.of(3), Optional.of(14));
        assertThat(needsUpdateThresholds.of(PROJECT)).isEqualTo(expected);
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(people, stateResolver);
    }

    @Test
    void returnsPartialAndEmptyNeedsUpdateThresholds_AC_022_4() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        BigDecimal rate = new BigDecimal("0.40");
        ProjectSettingsRow partial = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, rate, null, 4, null);
        ProjectSettingsRow empty = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(partial));
        given(settings.findByProjectId(UNKNOWN_PROJECT)).willReturn(Optional.of(empty));

        ProjectThresholds expected =
                new ProjectThresholds(Optional.of(rate), Optional.empty(), Optional.of(4), Optional.empty());
        assertThat(needsUpdateThresholds.of(PROJECT)).isEqualTo(expected);
        assertThat(needsUpdateThresholds.of(UNKNOWN_PROJECT)).isEqualTo(ProjectThresholds.EMPTY);
    }

    @Test
    void returnsSafeDefaultsForNullProjectIdWithoutCallingCollaborators_AC_022_5() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);

        assertThat(autoCloseSettings.of(null)).isEqualTo(new AutoClose(false, 8, 16));
        assertThat(projectResolvers.resolvers(null)).isEmpty();
        assertThat(projectResolvers.projectManagers(null)).isEmpty();
        assertThat(projectResolvers.defaultResolver(null)).isEmpty();
        assertThat(needsUpdateThresholds.of(null)).isEqualTo(ProjectThresholds.EMPTY);
        verifyNoInteractions(settings, people, stateResolver);
    }

    @Test
    void returnsSafeDefaultsForUnknownProjectId_AC_022_5_W_E10() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        given(settings.findByProjectId(UNKNOWN_PROJECT)).willReturn(Optional.empty());
        given(people.resolvers(UNKNOWN_PROJECT)).willReturn(Set.of());
        given(people.projectManagers(UNKNOWN_PROJECT)).willReturn(Set.of());

        assertThat(autoCloseSettings.of(UNKNOWN_PROJECT)).isEqualTo(new AutoClose(false, 8, 16));
        assertThat(projectResolvers.resolvers(UNKNOWN_PROJECT)).isEmpty();
        assertThat(projectResolvers.projectManagers(UNKNOWN_PROJECT)).isEmpty();
        assertThat(projectResolvers.defaultResolver(UNKNOWN_PROJECT)).isEmpty();
        assertThat(needsUpdateThresholds.of(UNKNOWN_PROJECT)).isEqualTo(ProjectThresholds.EMPTY);
        verifyNoInteractions(stateResolver);
    }

    @Test
    void propagatesTenantScopeExceptionWhenNoWorkspaceIsBound_AC_022_5() {
        given(tenantScope.currentWorkspaceId()).willThrow(new NoTenantException("no Workspace is bound"));

        assertThatThrownBy(() -> autoCloseSettings.of(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> autoCloseSettings.of(null)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> projectResolvers.resolvers(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> projectResolvers.projectManagers(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> projectResolvers.defaultResolver(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> needsUpdateThresholds.of(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> needsUpdateThresholds.of(null)).isInstanceOf(NoTenantException.class);
        verifyNoInteractions(settings, people, stateResolver);
    }

    @Test
    void propagatesDatabaseExceptionsFromRepositoryAndPeople_AC_022_6() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("db unavailable");
        given(settings.findByProjectId(PROJECT)).willThrow(failure);
        given(people.resolvers(PROJECT)).willThrow(failure);
        given(people.projectManagers(PROJECT)).willThrow(failure);

        assertThatThrownBy(() -> autoCloseSettings.of(PROJECT)).isSameAs(failure);
        assertThatThrownBy(() -> projectResolvers.defaultResolver(PROJECT)).isSameAs(failure);
        assertThatThrownBy(() -> needsUpdateThresholds.of(PROJECT)).isSameAs(failure);
        assertThatThrownBy(() -> projectResolvers.resolvers(PROJECT)).isSameAs(failure);
        assertThatThrownBy(() -> projectResolvers.projectManagers(PROJECT)).isSameAs(failure);
    }

    private static ProjectSettingsRow row(
            ProjectStatus status,
            UUID departmentId,
            boolean autoCloseEnabled,
            int reminderHours,
            int closeHours,
            UUID defaultResolverId,
            BigDecimal helpfulRate,
            Integer minRatings,
            Integer wrongMarks,
            Integer wrongDays) {
        return new ProjectSettingsRow(
                PROJECT,
                status,
                departmentId,
                true,
                null,
                autoCloseEnabled,
                reminderHours,
                closeHours,
                defaultResolverId,
                helpfulRate,
                minRatings,
                wrongMarks,
                wrongDays);
    }
}
