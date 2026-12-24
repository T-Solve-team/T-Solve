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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("autoCloseSwitchOnStates")
    void returnsAutoCloseEnabledOnlyWhenActiveAndSwitchOn_AC_022_2_AC_022_6_AC_015_7_W_E5(
            String scenario,
            ProjectStatus status,
            UUID departmentId,
            ProjectState resolvedState,
            boolean expectedEnabled) {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(status, departmentId, true, 4, 12, null, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(stateResolver.state(row)).willReturn(resolvedState);

        assertThat(autoCloseSettings.of(PROJECT)).isEqualTo(new AutoClose(expectedEnabled, 4, 12));
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(people);
    }

    private static Stream<Arguments> autoCloseSwitchOnStates() {
        return Stream.of(
                Arguments.of("active project", ProjectStatus.ACTIVE, DEPT, ProjectState.ACTIVE, true),
                Arguments.of(
                        "waiting to complete", ProjectStatus.ACTIVE, null, ProjectState.WAITING_TO_COMPLETE, false),
                Arguments.of("removed project", ProjectStatus.REMOVED, DEPT, ProjectState.REMOVED, false));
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
    void delegatesResolversAndProjectManagersToProjectPeople_AC_022_3() {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        given(people.resolvers(PROJECT)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));
        given(people.projectManagers(PROJECT)).willReturn(Set.of(PM_A));

        assertThat(projectResolvers.resolvers(PROJECT)).containsExactlyInAnyOrder(RESOLVER_A, RESOLVER_B);
        assertThat(projectResolvers.projectManagers(PROJECT)).containsExactly(PM_A);
        verifyNoInteractions(settings, stateResolver);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("defaultResolverMembershipCases")
    void returnsDefaultResolverOnlyWhileStillAResolver_AC_020_5_AC_022_3_AC_022_6(
            String scenario, Set<UUID> activeResolvers, Optional<UUID> expected) {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        ProjectSettingsRow row = row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, RESOLVER_A, null, null, null, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(people.resolvers(PROJECT)).willReturn(activeResolvers);

        assertThat(projectResolvers.defaultResolver(PROJECT)).isEqualTo(expected);
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(stateResolver);
    }

    private static Stream<Arguments> defaultResolverMembershipCases() {
        return Stream.of(
                Arguments.of("still a resolver", Set.of(RESOLVER_A, RESOLVER_B), Optional.of(RESOLVER_A)),
                Arguments.of("no longer a resolver", Set.of(RESOLVER_B), Optional.empty()));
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

    @ParameterizedTest(name = "{0}")
    @MethodSource("needsUpdateThresholdCases")
    void returnsConfiguredPartialOrEmptyNeedsUpdateThresholds_AC_022_4_AC_022_6(
            String scenario, ProjectSettingsRow row, ProjectThresholds expected) {
        given(tenantScope.currentWorkspaceId()).willReturn(WORKSPACE);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));

        assertThat(needsUpdateThresholds.of(PROJECT)).isEqualTo(expected);
        verify(settings).findByProjectId(PROJECT);
        verifyNoMoreInteractions(settings);
        verifyNoInteractions(people, stateResolver);
    }

    private static Stream<Arguments> needsUpdateThresholdCases() {
        BigDecimal fullRate = new BigDecimal("0.65");
        BigDecimal partialRate = new BigDecimal("0.40");
        return Stream.of(
                Arguments.of(
                        "all thresholds configured",
                        row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, fullRate, 10, 3, 14),
                        new ProjectThresholds(Optional.of(fullRate), Optional.of(10), Optional.of(3), Optional.of(14))),
                Arguments.of(
                        "partial thresholds",
                        row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, partialRate, null, 4, null),
                        new ProjectThresholds(
                                Optional.of(partialRate), Optional.empty(), Optional.of(4), Optional.empty())),
                Arguments.of(
                        "empty thresholds",
                        row(ProjectStatus.ACTIVE, DEPT, false, 8, 16, null, null, null, null, null),
                        ProjectThresholds.EMPTY));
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
