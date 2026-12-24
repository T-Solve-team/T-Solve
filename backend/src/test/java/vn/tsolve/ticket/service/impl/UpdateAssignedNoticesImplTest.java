package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.ticket.dto.UpdateAssignedNotice;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.repository.TicketRepository;

class UpdateAssignedNoticesImplTest {

    private static final UUID TICKET_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000020");

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final UpdateAssignedNoticesImpl notices = new UpdateAssignedNoticesImpl(tickets);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "OPS")
    void returnsNoticeWithProjectKeyOrNullWhenTicketExists(String projectKey) {
        Ticket ticket = Ticket.imported(
                "OPS-12",
                PROJECT_ID,
                TicketSource.SOLUTION_FORM,
                null,
                "VPN drops",
                null,
                null,
                null,
                new Ticket.Solution(null, "Cause", "Steps", null, null));
        ReflectionTestUtils.setField(ticket, "id", TICKET_ID);
        when(tickets.findById(TICKET_ID)).thenReturn(Optional.of(ticket));
        when(tickets.findProjectKey(PROJECT_ID)).thenReturn(Optional.ofNullable(projectKey));

        assertThat(notices.of(TICKET_ID))
                .contains(new UpdateAssignedNotice(TICKET_ID, "OPS-12", "VPN drops", projectKey));
    }

    @Test
    void returnsEmptyWithoutLookingUpProjectKeyWhenTicketIsMissing() {
        when(tickets.findById(TICKET_ID)).thenReturn(Optional.empty());

        assertThat(notices.of(TICKET_ID)).isEmpty();
        verify(tickets, never()).findProjectKey(any());
    }
}
