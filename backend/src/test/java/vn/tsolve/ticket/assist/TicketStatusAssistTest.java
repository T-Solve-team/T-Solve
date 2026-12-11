package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED;
import static vn.tsolve.ticket.entity.TicketStatus.DRAFT;
import static vn.tsolve.ticket.entity.TicketStatus.EXPIRED;
import static vn.tsolve.ticket.entity.TicketStatus.NEEDS_UPDATE;
import static vn.tsolve.ticket.entity.TicketStatus.PENDING_REVIEW;
import static vn.tsolve.ticket.entity.TicketStatus.PUBLISHED;
import static vn.tsolve.ticket.entity.TicketStatus.REJECTED;
import static vn.tsolve.ticket.entity.TicketStatus.UNPUBLISHED;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.event.TicketsPublishedEvent;
import vn.tsolve.ticket.event.TicketsUnpublishedEvent;
import vn.tsolve.ticket.service.impl.TicketTransitions;

class TicketStatusAssistTest {

    private static final Instant AT = Instant.parse("2026-12-07T03:00:00Z");

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TicketTransitions transitions = new TicketTransitions(events);

    @Test
    void draftMovesOnlyToPendingReviewAndNothingMovesToDraft_AC_005_1() {
        assertThat(DRAFT.canMoveTo(PENDING_REVIEW)).isTrue();
        for (TicketStatus target :
                List.of(DRAFT, PUBLISHED, REJECTED, CHANGES_REQUESTED, UNPUBLISHED, EXPIRED, NEEDS_UPDATE)) {
            assertThat(DRAFT.canMoveTo(target)).as("DRAFT -> %s", target).isFalse();
        }
        for (TicketStatus source : TicketStatus.values()) {
            assertThat(source.canMoveTo(DRAFT)).as("%s -> DRAFT", source).isFalse();
        }
    }

    @Test
    void needsUpdateTransitionsMatchTheStateMachine_AC_005_1() {
        assertThat(PUBLISHED.canMoveTo(NEEDS_UPDATE)).isTrue();
        assertThat(UNPUBLISHED.canMoveTo(NEEDS_UPDATE)).isTrue();
        assertThat(NEEDS_UPDATE.canMoveTo(PUBLISHED)).isTrue();
        assertThat(NEEDS_UPDATE.canMoveTo(UNPUBLISHED)).isTrue();

        for (TicketStatus source : List.of(DRAFT, PENDING_REVIEW, CHANGES_REQUESTED, EXPIRED, REJECTED, NEEDS_UPDATE)) {
            assertThat(source.canMoveTo(NEEDS_UPDATE))
                    .as("%s -> NEEDS_UPDATE", source)
                    .isFalse();
        }
        for (TicketStatus target : List.of(DRAFT, PENDING_REVIEW, CHANGES_REQUESTED, EXPIRED, REJECTED, NEEDS_UPDATE)) {
            assertThat(NEEDS_UPDATE.canMoveTo(target))
                    .as("NEEDS_UPDATE -> %s", target)
                    .isFalse();
        }
    }

    @Test
    void movingToNeedsUpdatePublishesOneEventWithAllIds_AC_012_8() {
        Ticket a = ticket(1, PUBLISHED);
        Ticket b = ticket(2, UNPUBLISHED);

        List<UUID> ids = transitions.move(List.of(a, b), NEEDS_UPDATE, AT);

        assertThat(ids).containsExactly(new UUID(0, 1), new UUID(0, 2));
        assertThat(a.getStatus()).isEqualTo(NEEDS_UPDATE);
        assertThat(b.getStatus()).isEqualTo(NEEDS_UPDATE);
        verify(events).publishEvent(new TicketsNeedUpdateEvent(ids, AT));
        verify(events, never()).publishEvent(any(TicketsPublishedEvent.class));
        verify(events, never()).publishEvent(any(TicketsUnpublishedEvent.class));
    }

    @Test
    void mixedBatchMovingToNeedsUpdateChangesNoneAndPublishesNoEvent_AC_012_8() {
        Ticket published = ticket(1, PUBLISHED);
        Ticket pending = ticket(2, PENDING_REVIEW);

        assertThatThrownBy(() -> transitions.move(List.of(published, pending), NEEDS_UPDATE, AT))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");

        assertThat(published.getStatus()).isEqualTo(PUBLISHED);
        assertThat(pending.getStatus()).isEqualTo(PENDING_REVIEW);
        verifyNoInteractions(events);
    }

    private static Ticket ticket(long id, TicketStatus status) {
        Ticket t = Ticket.imported(
                "ASSIST-" + id,
                null,
                TicketSource.UPDATE,
                null,
                "Title",
                null,
                null,
                null,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
        ReflectionTestUtils.setField(t, "id", new UUID(0, id));
        ReflectionTestUtils.setField(t, "status", status);
        return t;
    }
}
