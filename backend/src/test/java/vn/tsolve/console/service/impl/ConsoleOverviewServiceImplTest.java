package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.dto.WorkspaceLoadRow;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;

class ConsoleOverviewServiceImplTest {

    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final WorkspaceLoadService load = mock(WorkspaceLoadService.class);
    private final WorkspaceSignupRepository signups = mock(WorkspaceSignupRepository.class);
    private final ConsoleOverviewServiceImpl service = new ConsoleOverviewServiceImpl(catalog, load, signups);

    @BeforeEach
    void catalogCounts() {
        when(catalog.countByStatus()).thenReturn(Map.of(WorkspaceStatus.ACTIVE, 3L, WorkspaceStatus.SUSPENDED, 1L));
        when(signups.countByStatus("PENDING_APPROVAL")).thenReturn(4L);
    }

    @Test
    void countsActiveSuspendedFailingAndWaitingSignups_AC_006_1() {
        when(load.list(List.of(), List.of("FAILING"), null, null)).thenReturn(loadList(true));

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, 2L, 4));
        verify(load).list(List.of(), List.of("FAILING"), null, null);
    }

    @Test
    void keepsCatalogCountsAndNullFailingWhenLoadIsUnavailable_AC_006_2() {
        // rows are ignored when the load could not be read
        when(load.list(List.of(), List.of("FAILING"), null, null)).thenReturn(loadList(false));

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, null, 4));

        when(load.list(List.of(), List.of("FAILING"), null, null)).thenThrow(new IllegalStateException());

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, null, 4));
    }

    private static WorkspaceLoadList loadList(boolean available) {
        return new WorkspaceLoadList(
                available,
                Instant.parse("2026-12-17T03:30:00Z"),
                30,
                List.of(mock(WorkspaceLoadRow.class), mock(WorkspaceLoadRow.class)));
    }
}
