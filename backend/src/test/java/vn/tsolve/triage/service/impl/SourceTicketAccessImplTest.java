package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.triage.dto.OpenableTicket;

class SourceTicketAccessImplTest {

    private static final UUID ACCOUNT = new UUID(0, 1);

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketOpenAccess access = mock(TicketOpenAccess.class);
    private final SourceTicketAccessImpl sources = new SourceTicketAccessImpl(tickets, access);

    @Test
    void returnsOnlyOpenableTicketIdsAndTitles_BUG_475() {
        UUID visibleId = new UUID(0, 2);
        UUID restrictedId = new UUID(0, 3);
        UUID missingId = new UUID(0, 4);
        var visible = mock(Ticket.class);
        var restricted = mock(Ticket.class);
        when(tickets.findForReviewDetail(visibleId)).thenReturn(Optional.of(visible));
        when(tickets.findForReviewDetail(restrictedId)).thenReturn(Optional.of(restricted));
        when(tickets.findForReviewDetail(missingId)).thenReturn(Optional.empty());
        when(access.mayOpen(ACCOUNT, visible)).thenReturn(true);
        when(access.mayOpen(ACCOUNT, restricted)).thenReturn(false);
        when(visible.getTitle()).thenReturn("Reset VPN");

        assertThat(sources.openable(ACCOUNT, List.of(visibleId, restrictedId, missingId)))
                .containsExactly(new OpenableTicket(visibleId, "Reset VPN"));
    }

    @Test
    void skipsLookupForEmptyInput_BUG_475() {
        assertThat(sources.openable(ACCOUNT, List.of())).isEmpty();
        verifyNoInteractions(tickets, access);
    }
}
