package vn.tsolve.ticket.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TicketsNeedUpdateEventTest {

    private static final Instant MOVED_AT = Instant.parse("2026-12-09T01:00:00Z");

    @Test
    void rejectsNullMovedAt() {
        List<UUID> ids = List.of(UUID.randomUUID());

        assertThatThrownBy(() -> new TicketsNeedUpdateEvent(ids, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("movedAt is required");
    }

    @Test
    void copiesTicketIdsDefensively() {
        UUID first = UUID.randomUUID();
        List<UUID> ids = new ArrayList<>();
        ids.add(first);

        TicketsNeedUpdateEvent event = new TicketsNeedUpdateEvent(ids, MOVED_AT);
        ids.add(UUID.randomUUID());

        assertThat(event.ticketIds()).containsExactly(first);
        assertThat(event.movedAt()).isEqualTo(MOVED_AT);
        assertThatThrownBy(() -> event.ticketIds().add(UUID.randomUUID()))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
