package vn.tsolve.ticket.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.TicketReportRequest;
import vn.tsolve.ticket.service.TicketReportService;

class TicketReportControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final UUID TICKET_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");

    private final TicketReportService reports = mock(TicketReportService.class);
    private final TicketReportController controller = new TicketReportController(reports);

    @Test
    void reportDelegatesToServiceAndReturns201_AC_012_1() {
        TSolveUser actor = new TSolveUser(USER_ID, "tr@example.test", "An", Set.of(Role.TICKET_RESOLVER));

        var response = controller.report(actor, TICKET_ID, new TicketReportRequest("Outdated steps"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verify(reports).report(USER_ID, TICKET_ID, "Outdated steps");
    }

    @Test
    void rejectsMissingActorWithoutCallingService() {
        assertThatThrownBy(() -> controller.report(null, TICKET_ID, new TicketReportRequest("Outdated steps")))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(reports);
    }
}
