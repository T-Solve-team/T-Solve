package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository.NeedsUpdateReasonRow;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.ProjectKeyRow;
import vn.tsolve.ticket.repository.TicketRepository.ProjectManagerRow;
import vn.tsolve.ticket.service.NeedsUpdateNotices;
import vn.tsolve.ticket.service.impl.NeedsUpdateNoticesImpl;

class NeedsUpdateNotifierTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final NeedsUpdateNotices notices = mock(NeedsUpdateNotices.class);
    private final NeedsUpdateNotifier notifier =
            new NeedsUpdateNotifier(notifications, notices, mock(PlatformTransactionManager.class));

    private final UUID writer = UUID.randomUUID();
    private final UUID manager = UUID.randomUUID();
    private final Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");

    private NeedsUpdateNotice notice(UUID id, UUID writerId, String reason) {
        return new NeedsUpdateNotice(id, "SRC-1", "Login restored", "HELP", writerId, Set.of(manager), reason, movedAt);
    }

    @Test
    void AC_001_1_mapsNeedsUpdateToNotifyForAuthorAndManagers() {
        UUID id = UUID.randomUUID();
        when(notices.of(List.of(id), movedAt)).thenReturn(List.of(notice(id, writer, "Low helpful rate: 2 of 6")));

        notifier.onTicketsNeedUpdate(new TicketsNeedUpdateEvent(List.of(id), movedAt));

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(writer, manager)),
                        eq(NotificationType.SOLUTION_NEEDS_UPDATE),
                        target.capture(),
                        eq("Low helpful rate: 2 of 6"),
                        eq("needs-update:" + movedAt));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.SOLUTION, id.toString(), "Login restored", "SRC-1", null, "HELP"));
    }

    @Test
    void AC_001_1_aTicketWithoutWriterNotifiesOnlyManagers() {
        UUID id = UUID.randomUUID();
        when(notices.of(List.of(id), movedAt)).thenReturn(List.of(notice(id, null, null)));

        notifier.onTicketsNeedUpdate(new TicketsNeedUpdateEvent(List.of(id), movedAt));

        verify(notifications)
                .notify(eq(Set.of(manager)), eq(NotificationType.SOLUTION_NEEDS_UPDATE), any(), eq(null), any());
    }

    @Test
    void AC_001_5_aFailureForOneTicketDoesNotStopTheOthersOrEscape() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(notices.of(List.of(first, second), movedAt))
                .thenReturn(List.of(notice(first, writer, "a"), notice(second, writer, "b")));
        doThrow(new IllegalArgumentException("boom")).when(notifications).notify(any(), any(), any(), eq("a"), any());

        notifier.onTicketsNeedUpdate(new TicketsNeedUpdateEvent(List.of(first, second), movedAt));

        verify(notifications, times(2)).notify(any(), any(), any(), any(), any());
    }

    @Test
    void usesTheMoveTimeCarriedByTheEventAsTheKey_BUG_445() {
        UUID id = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Instant laterUpdatedAt = movedAt.plusSeconds(300);
        Ticket ticket = Ticket.manual(
                "SRC-445",
                projectId,
                null,
                "Login restored",
                null,
                "Linh",
                writer,
                null,
                new Ticket.Solution("s", "r", "steps", null, null));
        ReflectionTestUtils.setField(ticket, "id", id);
        ticket.moveTo(TicketStatus.NEEDS_UPDATE, movedAt);
        ticket.assignUpdate(UUID.randomUUID(), laterUpdatedAt);
        assertThat(ticket.getUpdatedAt()).isEqualTo(laterUpdatedAt);

        TicketRepository ticketRepository = mock(TicketRepository.class);
        TicketDecisionRepository decisionRepository = mock(TicketDecisionRepository.class);
        when(ticketRepository.findAllById(List.of(id))).thenReturn(List.of(ticket));
        when(ticketRepository.findProjectManagerIdsByProjectIds(Set.of(projectId)))
                .thenReturn(List.of(projectManager(projectId, manager)));
        when(ticketRepository.findProjectKeys(Set.of(projectId))).thenReturn(List.of(projectKey(projectId, "HELP")));
        when(decisionRepository.findNewestNeedsUpdateReasons(List.of(id))).thenReturn(List.of(reason(id, "Outdated")));

        NeedsUpdateNotices realNotices = new NeedsUpdateNoticesImpl(ticketRepository, decisionRepository);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        NeedsUpdateNotifier wired = new NeedsUpdateNotifier(notifications, realNotices, transactions);

        wired.onTicketsNeedUpdate(new TicketsNeedUpdateEvent(List.of(id), movedAt));

        verify(notifications)
                .notify(
                        eq(Set.of(writer, manager)),
                        eq(NotificationType.SOLUTION_NEEDS_UPDATE),
                        any(),
                        eq("Outdated"),
                        eq("needs-update:" + movedAt));
    }

    private static ProjectManagerRow projectManager(UUID projectId, UUID userId) {
        return new ProjectManagerRow() {
            @Override
            public UUID getProjectId() {
                return projectId;
            }

            @Override
            public UUID getUserId() {
                return userId;
            }
        };
    }

    private static ProjectKeyRow projectKey(UUID projectId, String projectKey) {
        return new ProjectKeyRow() {
            @Override
            public UUID getProjectId() {
                return projectId;
            }

            @Override
            public String getProjectKey() {
                return projectKey;
            }
        };
    }

    private static NeedsUpdateReasonRow reason(UUID ticketId, String feedback) {
        return new NeedsUpdateReasonRow() {
            @Override
            public UUID getTicketId() {
                return ticketId;
            }

            @Override
            public String getFeedback() {
                return feedback;
            }
        };
    }
}
