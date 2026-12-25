package vn.tsolve.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.ImportHistoryItem;
import vn.tsolve.ticket.dto.ImportHistoryQuery;
import vn.tsolve.ticket.entity.ImportBatchStatus;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.service.ImportHistoryService;

class ImportHistoryControllerTest {

    @Test
    void getImportHistoryDelegatesQueryAndWrapsPagedModel() {
        ImportHistoryService history = mock(ImportHistoryService.class);
        ImportHistoryController controller = new ImportHistoryController(history);
        TSolveUser user = new TSolveUser(
                UUID.fromString("00000000-0000-0000-0000-000000000010"),
                "pm@example.test",
                "An",
                Set.of(Role.PROJECT_MANAGER));
        UUID projectId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 14);
        ImportHistoryItem item = new ImportHistoryItem(
                1L,
                Instant.EPOCH,
                "An",
                new ImportHistoryItem.Project(projectId, "OPS"),
                new ImportHistoryItem.Department(UUID.fromString("00000000-0000-0000-0000-000000000002"), "IT"),
                TicketSource.CSV,
                from,
                to,
                "tickets.csv",
                3,
                1,
                0,
                ImportBatchStatus.COMPLETED,
                null);
        ImportHistoryQuery expectedQuery = new ImportHistoryQuery(projectId, TicketSource.CSV, from, to, 1, 10);
        when(history.list(user, expectedQuery)).thenReturn(new PageImpl<>(List.of(item), PageRequest.of(1, 10), 11));

        var response = controller.getImportHistory(projectId, TicketSource.CSV, from, to, 1, 10, user);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().getContent()).containsExactly(item);
        assertThat(response.getBody().getMetadata().totalElements()).isEqualTo(11);
        verify(history).list(user, expectedQuery);
    }
}
