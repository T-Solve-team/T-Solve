package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest
    @CsvSource({
        "true, ACTIVE, true",
        "false, ACTIVE, false",
        "true, WAITING_TO_COMPLETE, false",
        "true, REMOVED, false",
    })
    void answersOnOnlyForAnActiveProjectWithItsSwitchOn_BUG_565_AC_022_1_AC_015_7(
            boolean assistEnabled, ProjectState state, boolean expected) {
        ProjectSettingsRow row = row(assistEnabled, new BigDecimal("0.85"));
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        lenient().when(stateResolver.state(row)).thenReturn(state);

        assertThat(assist.of(PROJECT)).isEqualTo(new AssistSetting(expected, 0.85));
        assertThat(dashboard.confidenceThreshold(PROJECT)).hasValue(0.85);
    }

    @Test
    void answersNoThresholdWhenTheProjectHasNone_BUG_565_AC_022_1() {
        ProjectSettingsRow row = row(true, null);
        given(settings.findByProjectId(PROJECT)).willReturn(Optional.of(row));
        given(stateResolver.state(row)).willReturn(ProjectState.ACTIVE);

        assertThat(assist.of(PROJECT)).isEqualTo(new AssistSetting(true, null));
        assertThat(dashboard.confidenceThreshold(PROJECT)).isEmpty();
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
