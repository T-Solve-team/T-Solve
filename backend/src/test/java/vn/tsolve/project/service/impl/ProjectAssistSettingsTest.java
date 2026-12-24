package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.OptionalDouble;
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
import vn.tsolve.triage.dto.AssistSetting;

/** BUG-565: triage and the dashboard read the Project's own Issue Assist settings, not a stand-in. */
@ExtendWith(MockitoExtension.class)
class ProjectAssistSettingsTest {
    private static final UUID PROJECT = new UUID(542, 100);

    @Mock
    private TenantScope tenantScope;

    @Mock
    private ProjectSettingsRepository settings;

    @Mock
    private ProjectStateResolver stateResolver;

    @Mock
    private ProjectPeople people;

    private ProjectAssistSettings assist;
    private ProjectConfidenceThreshold dashboard;

    @BeforeEach
    void setUp() {
        ProjectAssistPorts ports = new ProjectAssistPorts(tenantScope, settings, stateResolver, people);
        assist = new ProjectAssistSettings(ports);
        dashboard = new ProjectConfidenceThreshold(ports);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("assistSettingCases")
    void answersOnOnlyForAnActiveProjectWithItsSwitchOn_BUG_565_AC_022_1_AC_015_7(
            String scenario,
            boolean assistEnabled,
            ProjectState state,
            BigDecimal threshold,
            AssistSetting expectedAssist,
            OptionalDouble expectedDashboard) {
        ProjectSettingsRow row = row(assistEnabled, threshold);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        lenient().when(stateResolver.state(row)).thenReturn(state);

        assertThat(assist.of(PROJECT)).isEqualTo(expectedAssist);
        assertThat(dashboard.confidenceThreshold(PROJECT)).isEqualTo(expectedDashboard);
    }

    private static Stream<Arguments> assistSettingCases() {
        BigDecimal threshold = new BigDecimal("0.85");
        return Stream.of(
                Arguments.of(
                        "active with switch on and threshold",
                        true,
                        ProjectState.ACTIVE,
                        threshold,
                        new AssistSetting(true, 0.85),
                        OptionalDouble.of(0.85)),
                Arguments.of(
                        "active with switch off",
                        false,
                        ProjectState.ACTIVE,
                        threshold,
                        new AssistSetting(false, 0.85),
                        OptionalDouble.of(0.85)),
                Arguments.of(
                        "waiting to complete",
                        true,
                        ProjectState.WAITING_TO_COMPLETE,
                        threshold,
                        new AssistSetting(false, 0.85),
                        OptionalDouble.of(0.85)),
                Arguments.of(
                        "removed",
                        true,
                        ProjectState.REMOVED,
                        threshold,
                        new AssistSetting(false, 0.85),
                        OptionalDouble.of(0.85)),
                Arguments.of(
                        "active with switch on and no threshold",
                        true,
                        ProjectState.ACTIVE,
                        null,
                        new AssistSetting(true, null),
                        OptionalDouble.empty()));
    }

    @Test
    void answersOffForANullOrUnknownProject_AC_022_5() {
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.empty());

        assertThat(assist.of(null)).isEqualTo(new AssistSetting(false, null));
        assertThat(assist.of(PROJECT)).isEqualTo(new AssistSetting(false, null));
        assertThat(dashboard.confidenceThreshold(null)).isEmpty();
        assertThat(dashboard.confidenceThreshold(PROJECT)).isEmpty();
    }

    @Test
    void throwsWithoutABoundWorkspace_AC_022_5() {
        given(tenantScope.currentWorkspaceId()).willThrow(new NoTenantException("no Workspace is bound"));

        assertThatThrownBy(() -> assist.of(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> assist.of(null)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> dashboard.confidenceThreshold(PROJECT)).isInstanceOf(NoTenantException.class);
        verifyNoInteractions(settings);
    }

    @Test
    void throwsWhenTheDatabaseReadFails_AC_022_6() {
        var failure = new DataAccessResourceFailureException("db unavailable");
        given(settings.findByProjectId(PROJECT)).willThrow(failure);

        assertThatThrownBy(() -> assist.of(PROJECT)).isSameAs(failure);
        assertThatThrownBy(() -> dashboard.confidenceThreshold(PROJECT)).isSameAs(failure);
    }

    private static ProjectSettingsRow row(boolean assistEnabled, BigDecimal threshold) {
        return new ProjectSettingsRow(
                PROJECT,
                ProjectStatus.ACTIVE,
                new UUID(542, 10),
                assistEnabled,
                threshold,
                false,
                8,
                16,
                null,
                null,
                null,
                null,
                null);
    }
}
