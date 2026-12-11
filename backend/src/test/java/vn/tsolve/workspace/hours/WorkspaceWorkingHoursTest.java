package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;
import vn.tsolve.workspace.service.impl.BoundWorkspace;

class WorkspaceWorkingHoursTest {
    private static final UUID REQUEST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID JOB = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final WorkingHoursSettings TOKYO = new WorkingHoursSettings(
            LocalTime.of(9, 0), LocalTime.of(12, 0), EnumSet.of(DayOfWeek.MONDAY), ZoneId.of("Asia/Tokyo"));

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkerTenantService worker = mock(WorkerTenantService.class);
    private final WorkspaceInfoRepository repository = mock(WorkspaceInfoRepository.class);

    @SuppressWarnings("unchecked")
    private static ObjectProvider<WorkerTenantService> provider(WorkerTenantService worker) {
        ObjectProvider<WorkerTenantService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(worker);
        return provider;
    }

    private WorkspaceWorkingHours hours(WorkerTenantService boundWorker) {
        return new WorkspaceWorkingHours(new BoundWorkspace(scope, provider(boundWorker)), repository);
    }

    private void row(UUID id, WorkingHoursSettings settings) {
        when(repository.findById(id))
                .thenReturn(
                        Optional.of(new WorkspaceInfo(id, "Example", "https://example.atlassian.net", null, settings)));
    }

    @Test
    @DisplayName("AC-018.1 current() returns the stored hours of the request's Workspace")
    void readsRequestWorkspace_AC_018_1() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        row(REQUEST, TOKYO);
        assertThat(hours(null).current()).isEqualTo(TOKYO);
    }

    @Test
    @DisplayName("AC-018.1 a worker job's bound Workspace wins over the request scope")
    void readsWorkerWorkspace_AC_018_1() {
        when(worker.currentWorkspaceId()).thenReturn(Optional.of(JOB));
        row(JOB, TOKYO);
        assertThat(hours(worker).current()).isEqualTo(TOKYO);
        verify(repository).findById(JOB);
        verifyNoMoreInteractions(scope);
    }

    @Test
    @DisplayName("AC-018.2 a Workspace not set up counts in the default (WH-E12)")
    void defaultsWithoutRow_AC_018_2() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        assertThat(hours(null).current()).isEqualTo(WorkingHoursSettings.DEFAULT);
    }

    @Test
    @DisplayName("AC-018.3 nothing bound: every method throws IllegalStateException")
    void refusesUnbound_AC_018_3() {
        when(worker.currentWorkspaceId()).thenReturn(Optional.empty());
        when(scope.currentWorkspaceId()).thenThrow(new IllegalArgumentException("no tenant"));
        WorkspaceWorkingHours unbound = hours(worker);
        Instant now = Instant.parse("2026-12-11T01:00:00Z");
        assertThatThrownBy(unbound::current).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unbound.plus(now, Duration.ofHours(1))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unbound.between(now, now.plusSeconds(60))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("AC-018.3 a null Workspace from the request scope is not bound either")
    void refusesNullScope_AC_018_3() {
        assertThatThrownBy(() -> hours(null).current()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("AC-018.4 AC-018.6 plus and between count in the stored hours")
    void countsInStoredHours_AC_018_4() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        row(REQUEST, TOKYO);
        // Monday 2026-12-14 11:00 Tokyo = 02:00Z; 2 h of working time ends at 12:00 that day, then next Monday 10:00.
        Instant monday11 = Instant.parse("2026-12-14T02:00:00Z");
        assertThat(hours(null).plus(monday11, Duration.ofHours(2))).isEqualTo(Instant.parse("2026-12-21T01:00:00Z"));
        assertThat(hours(null).between(monday11, Instant.parse("2026-12-21T01:00:00Z")))
                .isEqualTo(Duration.ofHours(2));
    }

    @Test
    @DisplayName("AC-018.9 hours saved through the Workspace update apply to the next call, no cache")
    void readsEveryCall_AC_018_9() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        WorkspaceInfo stored = new WorkspaceInfo(REQUEST, "Example", "https://example.atlassian.net", null);
        when(repository.findById(REQUEST)).thenReturn(Optional.of(stored));
        WorkspaceWorkingHours bean = hours(null);
        // Monday 2026-12-14 02:30Z: 09:30 in Ho Chi Minh City (default), 11:30 in Tokyo.
        Instant monday = Instant.parse("2026-12-14T02:30:00Z");
        assertThat(bean.plus(monday, Duration.ofHours(3))).isEqualTo(Instant.parse("2026-12-14T05:30:00Z"));
        stored.changeWorkingHours(TOKYO);
        assertThat(bean.plus(monday, Duration.ofHours(3))).isEqualTo(Instant.parse("2026-12-21T02:30:00Z"));
        verify(repository, times(2)).findById(REQUEST);
    }

    @Test
    @DisplayName("AC-018.12 reading the hours writes nothing and calls nothing outside")
    void readsOnly_AC_018_12() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        row(REQUEST, TOKYO);
        hours(null).plus(Instant.parse("2026-12-14T02:00:00Z"), Duration.ofMinutes(30));
        verify(repository).findById(REQUEST);
        verifyNoMoreInteractions(repository);
    }
}
