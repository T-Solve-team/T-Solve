package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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

/** Minimal branch set of WorkspaceWorkingHours and of BoundWorkspace's worker and failing-scope paths. */
class WorkspaceWorkingHoursTest {
    private static final UUID REQUEST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID JOB = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final WorkingHoursSettings TOKYO = new WorkingHoursSettings(
            LocalTime.of(9, 0), LocalTime.of(12, 0), EnumSet.of(DayOfWeek.MONDAY), ZoneId.of("Asia/Tokyo"));

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceInfoRepository repository = mock(WorkspaceInfoRepository.class);

    @SuppressWarnings("unchecked")
    private WorkspaceWorkingHours hours(WorkerTenantService worker) {
        ObjectProvider<WorkerTenantService> workers = mock(ObjectProvider.class);
        when(workers.getIfAvailable()).thenReturn(worker);
        return new WorkspaceWorkingHours(new BoundWorkspace(scope, workers), repository);
    }

    @Test
    @DisplayName("AC-018.1 current() returns the stored hours of the request's Workspace")
    void readsRequestWorkspace_AC_018_1() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        when(repository.findById(REQUEST))
                .thenReturn(Optional.of(
                        new WorkspaceInfo(REQUEST, "Example", "https://example.atlassian.net", null, TOKYO)));
        assertThat(hours(null).current()).isEqualTo(TOKYO);
    }

    @Test
    @DisplayName(
            "AC-018.1 AC-018.2 a worker job's Workspace not set up counts in the default, without the request scope")
    void defaultsForWorkerWorkspace_AC_018_2() {
        WorkerTenantService worker = mock(WorkerTenantService.class);
        when(worker.currentWorkspaceId()).thenReturn(Optional.of(JOB));
        assertThat(hours(worker).current()).isEqualTo(WorkingHoursSettings.DEFAULT);
        verify(repository).findById(JOB);
        verifyNoInteractions(scope);
    }

    @Test
    @DisplayName("AC-018.3 nothing bound: the worker binds none and the request scope throws -> IllegalStateException")
    void refusesUnbound_AC_018_3() {
        WorkerTenantService worker = mock(WorkerTenantService.class);
        when(worker.currentWorkspaceId()).thenReturn(Optional.empty());
        when(scope.currentWorkspaceId()).thenThrow(new IllegalArgumentException("no tenant"));
        assertThatThrownBy(() -> hours(worker).current()).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("AC-018.4 AC-018.6 AC-018.9 AC-018.12 plus and between read the hours on every call, read only")
    void countsInHoursReadEachCall_AC_018_9() {
        when(scope.currentWorkspaceId()).thenReturn(REQUEST);
        WorkspaceInfo stored = new WorkspaceInfo(REQUEST, "Example", "https://example.atlassian.net", null);
        when(repository.findById(REQUEST)).thenReturn(Optional.of(stored));
        WorkspaceWorkingHours bean = hours(null);
        // Monday 2026-12-14 02:30Z is 09:30 in Ho Chi Minh City (default), 11:30 in Tokyo.
        Instant monday = Instant.parse("2026-12-14T02:30:00Z");
        assertThat(bean.plus(monday, Duration.ofHours(3))).isEqualTo(Instant.parse("2026-12-14T05:30:00Z"));
        stored.changeWorkingHours(TOKYO);
        assertThat(bean.between(monday, Instant.parse("2026-12-21T02:30:00Z"))).isEqualTo(Duration.ofHours(3));
        verify(repository, times(2)).findById(REQUEST);
        verifyNoMoreInteractions(repository);
    }
}
