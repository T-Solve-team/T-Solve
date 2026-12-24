package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.impl.ReviewCalendar;
import vn.tsolve.ticket.service.impl.TicketTransitions;
import vn.tsolve.ticket.service.impl.UpdateSolutionServiceImpl;

/** The part of Update Solution that ticket-review calls inside its Reject transaction (AC-013.8, AC-013.9). */
class UpdateSolutionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T04:00:00Z");

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final UpdateSolutionServiceImpl service = new UpdateSolutionServiceImpl(
            tickets,
            decisions,
            new TicketTransitions(events),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC),
            new ReviewCalendar(FixedWorkingHours.DEFAULT));

    @Test
    void movesTheReplacedTicketFromUnpublishedToNeedsUpdateWhenItsVersionIsRejected_AC_013_8() {
        Ticket old = ticket(1, TicketStatus.UNPUBLISHED, TicketSource.MANUAL, null);
        Ticket rejected = ticket(2, TicketStatus.REJECTED, TicketSource.UPDATE, old.getId());
        lock(rejected, old);

        service.onVersionRejected(List.of(rejected.getId()));

        assertThat(old.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        assertThat(rejected.getStatus()).isEqualTo(TicketStatus.REJECTED);
        verify(events).publishEvent(new TicketsNeedUpdateEvent(List.of(old.getId()), NOW));
    }

    @Test
    void leavesTheChainAloneWhenTheRejectedTicketIsNotAVersion_AC_013_8() {
        Ticket solutionForm = ticket(3, TicketStatus.REJECTED, TicketSource.SOLUTION_FORM, null);
        lock(solutionForm);

        service.onVersionRejected(List.of(solutionForm.getId()));

        verifyNoInteractions(events);
    }

    @Test
    void keepsTheReplacedTicketUnpublishedAndNeverReturnsItToNeedsUpdateOnPublish_AC_013_9() {
        // A Published new version needs no hook: the service moves a replaced Ticket only on Reject.
        Ticket old = ticket(4, TicketStatus.UNPUBLISHED, TicketSource.MANUAL, null);
        Ticket published = ticket(5, TicketStatus.PUBLISHED, TicketSource.UPDATE, old.getId());

        service.onVersionRejected(List.of());

        assertThat(old.getStatus()).isEqualTo(TicketStatus.UNPUBLISHED);
        assertThat(published.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        verifyNoInteractions(events);
    }

    private void lock(Ticket... stored) {
        when(tickets.lockForReview(anyCollection())).thenAnswer(call -> {
            Collection<?> ids = call.getArgument(0);
            return java.util.Arrays.stream(stored)
                    .filter(ticket -> ids.contains(ticket.getId()))
                    .toList();
        });
    }

    private static Ticket ticket(long n, TicketStatus status, TicketSource source, UUID replaces) {
        Ticket ticket = Ticket.imported(
                "KAN-" + n,
                new UUID(13, 1),
                source,
                null,
                "Title",
                "Description",
                "Writer",
                null,
                new Ticket.Solution(null, "Cause", "Steps", null, null));
        ReflectionTestUtils.setField(ticket, "id", new UUID(13, n));
        ReflectionTestUtils.setField(ticket, "status", status);
        ReflectionTestUtils.setField(ticket, "replacesTicketId", replaces);
        return ticket;
    }
}
