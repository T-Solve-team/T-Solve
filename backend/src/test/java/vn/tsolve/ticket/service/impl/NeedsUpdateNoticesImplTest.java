package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;

class NeedsUpdateNoticesImplTest {

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final NeedsUpdateNoticesImpl notices = new NeedsUpdateNoticesImpl(tickets, decisions);

    @Test
    void usesThePassedMoveTimeInsteadOfTicketUpdatedAt_BUG_445() {
        UUID id = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID writerId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");
        Instant laterUpdatedAt = Instant.parse("2026-12-09T01:05:00Z");

        Ticket ticket = ticket(id, projectId, writerId, "SRC-445");
        ticket.moveTo(TicketStatus.NEEDS_UPDATE, movedAt);
        ticket.assignUpdate(UUID.randomUUID(), laterUpdatedAt);
        assertThat(ticket.getUpdatedAt()).isEqualTo(laterUpdatedAt);

        when(tickets.findAllById(List.of(id))).thenReturn(List.of(ticket));
        when(tickets.findProjectManagerIds(projectId)).thenReturn(List.of(managerId));
        when(tickets.findProjectKey(projectId)).thenReturn(Optional.of("HELP"));
        when(decisions.findNewestNeedsUpdateReason(id)).thenReturn(Optional.of("Outdated steps"));

        List<NeedsUpdateNotice> result = notices.of(List.of(id), movedAt);

        NeedsUpdateNotice expected = new NeedsUpdateNotice(
                id, "SRC-445", "Login restored", "HELP", writerId, Set.of(managerId), "Outdated steps", movedAt);
        assertThat(result).containsExactly(expected);
        assertThat(result.getFirst().movedAt()).isEqualTo(movedAt).isNotEqualTo(laterUpdatedAt);
    }

    @Test
    void skipsTicketsThatAreNoLongerInNeedsUpdate() {
        UUID needsUpdateId = UUID.randomUUID();
        UUID publishedId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID writerId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");

        Ticket needsUpdate = ticket(needsUpdateId, projectId, writerId, "SRC-1");
        needsUpdate.moveTo(TicketStatus.NEEDS_UPDATE, movedAt);
        Ticket published = ticket(publishedId, projectId, writerId, "SRC-2");

        when(tickets.findAllById(List.of(needsUpdateId, publishedId))).thenReturn(List.of(needsUpdate, published));
        when(tickets.findProjectManagerIds(projectId)).thenReturn(List.of(managerId));
        when(tickets.findProjectKey(projectId)).thenReturn(Optional.of("HELP"));
        when(decisions.findNewestNeedsUpdateReason(needsUpdateId)).thenReturn(Optional.empty());

        List<NeedsUpdateNotice> result = notices.of(List.of(needsUpdateId, publishedId), movedAt);

        NeedsUpdateNotice expected = new NeedsUpdateNotice(
                needsUpdateId, "SRC-1", "Login restored", "HELP", writerId, Set.of(managerId), null, movedAt);
        assertThat(result).containsExactly(expected);
    }

    private static Ticket ticket(UUID id, UUID projectId, UUID writerId, String key) {
        Ticket ticket = Ticket.manual(
                key,
                projectId,
                null,
                "Login restored",
                null,
                "Linh",
                writerId,
                null,
                new Ticket.Solution("s", "r", "steps", null, null));
        ReflectionTestUtils.setField(ticket, "id", id);
        return ticket;
    }
}
