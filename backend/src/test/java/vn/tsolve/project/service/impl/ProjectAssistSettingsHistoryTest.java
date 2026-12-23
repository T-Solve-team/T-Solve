package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.analytics.service.port.AssistSettingsHistory.ThresholdChange;
import vn.tsolve.common.tenant.NoTenantException;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.repository.ProjectAssistHistoryRepository;

class ProjectAssistSettingsHistoryTest {
    private static final UUID PROJECT = new UUID(542, 100);
    private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-12-31T00:00:00Z");

    private final TenantScope tenantScope = mock(TenantScope.class);
    private final ProjectAssistHistoryRepository repository = mock(ProjectAssistHistoryRepository.class);
    private final ProjectAssistSettingsHistory history = new ProjectAssistSettingsHistory(tenantScope, repository);

    @Test
    void answersFromStoredHistory_AC_022_8() {
        var change = new ThresholdChange(FROM, null, new BigDecimal("0.80"));
        given(repository.findFirstEnabledAt(PROJECT)).willReturn(Optional.of(FROM));
        given(repository.findThresholdChanges(PROJECT, FROM, TO)).willReturn(List.of(change));

        assertThat(history.firstEnabledAt(PROJECT)).contains(FROM);
        assertThat(history.thresholdChanges(PROJECT, FROM, TO)).containsExactly(change);
    }

    @Test
    void answersNothingForANullProject_AC_022_8() {
        assertThat(history.firstEnabledAt(null)).isEmpty();
        assertThat(history.thresholdChanges(null, FROM, TO)).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void throwsWithoutABoundWorkspace_AC_022_8() {
        given(tenantScope.currentWorkspaceId()).willThrow(new NoTenantException("no Workspace is bound"));

        assertThatThrownBy(() -> history.firstEnabledAt(PROJECT)).isInstanceOf(NoTenantException.class);
        assertThatThrownBy(() -> history.thresholdChanges(PROJECT, FROM, TO)).isInstanceOf(NoTenantException.class);
        verifyNoInteractions(repository);
    }
}
