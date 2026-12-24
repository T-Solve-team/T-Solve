package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository.NeedsUpdateReasonRow;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.ProjectKeyRow;
import vn.tsolve.ticket.repository.TicketRepository.ProjectManagerRow;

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
        when(tickets.findProjectManagerIdsByProjectIds(Set.of(projectId)))
                .thenReturn(List.of(projectManager(projectId, managerId)));
        when(tickets.findProjectKeys(Set.of(projectId))).thenReturn(List.of(projectKey(projectId, "HELP")));
        when(decisions.findNewestNeedsUpdateReasons(List.of(id))).thenReturn(List.of(reason(id, "Outdated steps")));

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
        when(tickets.findProjectManagerIdsByProjectIds(Set.of(projectId)))
                .thenReturn(List.of(projectManager(projectId, managerId)));
        when(tickets.findProjectKeys(Set.of(projectId))).thenReturn(List.of(projectKey(projectId, "HELP")));
        when(decisions.findNewestNeedsUpdateReasons(List.of(needsUpdateId))).thenReturn(List.of());

        List<NeedsUpdateNotice> result = notices.of(List.of(needsUpdateId, publishedId), movedAt);

        NeedsUpdateNotice expected = new NeedsUpdateNotice(
                needsUpdateId, "SRC-1", "Login restored", "HELP", writerId, Set.of(managerId), null, movedAt);
        assertThat(result).containsExactly(expected);
    }

    @Test
    void oneQueryPerKindForManyTicketsOfTwoProjects() {
        UUID projectA = UUID.randomUUID();
        UUID projectB = UUID.randomUUID();
        UUID managerA1 = UUID.randomUUID();
        UUID managerA2 = UUID.randomUUID();
        UUID managerB = UUID.randomUUID();
        UUID writerA = UUID.randomUUID();
        UUID writerB = UUID.randomUUID();
        UUID t1Id = UUID.randomUUID();
        UUID t2Id = UUID.randomUUID();
        UUID t3Id = UUID.randomUUID();
        UUID t4Id = UUID.randomUUID();
        Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");

        Ticket t1 = needsUpdateTicket(t1Id, projectA, writerA, "SRC-1", movedAt);
        Ticket t2 = needsUpdateTicket(t2Id, projectA, writerA, "SRC-2", movedAt);
        Ticket t3 = needsUpdateTicket(t3Id, projectB, writerB, "SRC-3", movedAt);
        Ticket t4 = needsUpdateTicket(t4Id, projectB, null, "SRC-4", movedAt);
        List<UUID> requestedIds = List.of(t1Id, t2Id, t3Id, t4Id);
        Set<UUID> projectIds = Set.of(projectA, projectB);

        when(tickets.findAllById(requestedIds)).thenReturn(List.of(t1, t2, t3, t4));
        when(tickets.findProjectManagerIdsByProjectIds(projectIds))
                .thenReturn(List.of(
                        projectManager(projectA, managerA1),
                        projectManager(projectA, managerA2),
                        projectManager(projectB, managerB)));
        when(tickets.findProjectKeys(projectIds))
                .thenReturn(List.of(projectKey(projectA, "ALPHA"), projectKey(projectB, "BETA")));
        when(decisions.findNewestNeedsUpdateReasons(requestedIds))
                .thenReturn(List.of(reason(t1Id, "Reason 1"), reason(t2Id, "Reason 2"), reason(t4Id, "Reason 4")));

        List<NeedsUpdateNotice> result = notices.of(requestedIds, movedAt);

        assertThat(result)
                .containsExactly(
                        new NeedsUpdateNotice(
                                t1Id,
                                "SRC-1",
                                "Login restored",
                                "ALPHA",
                                writerA,
                                Set.of(managerA1, managerA2),
                                "Reason 1",
                                movedAt),
                        new NeedsUpdateNotice(
                                t2Id,
                                "SRC-2",
                                "Login restored",
                                "ALPHA",
                                writerA,
                                Set.of(managerA1, managerA2),
                                "Reason 2",
                                movedAt),
                        new NeedsUpdateNotice(
                                t3Id, "SRC-3", "Login restored", "BETA", writerB, Set.of(managerB), null, movedAt),
                        new NeedsUpdateNotice(
                                t4Id, "SRC-4", "Login restored", "BETA", null, Set.of(managerB), "Reason 4", movedAt));
        verify(tickets, times(1)).findAllById(requestedIds);
        verify(tickets, times(1)).findProjectManagerIdsByProjectIds(projectIds);
        verify(tickets, times(1)).findProjectKeys(projectIds);
        verify(decisions, times(1)).findNewestNeedsUpdateReasons(requestedIds);
        verify(tickets, never()).findProjectManagerIds(any());
        verify(tickets, never()).findProjectKey(any());
        verify(decisions, never()).findNewestNeedsUpdateReason(any());
    }

    @Test
    void keepsTheSameNoticesAsBefore() {
        UUID unknownId = UUID.randomUUID();
        UUID publishedId = UUID.randomUUID();
        UUID withKeyAndReasonId = UUID.randomUUID();
        UUID missingKeyAndNoReasonId = UUID.randomUUID();
        UUID nullReasonRowId = UUID.randomUUID();
        UUID projectA = UUID.randomUUID();
        UUID missingProject = UUID.randomUUID();
        UUID publishedProject = UUID.randomUUID();
        UUID writerId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");

        Ticket withKeyAndReason = needsUpdateTicket(withKeyAndReasonId, projectA, writerId, "SRC-10", movedAt);
        Ticket published = ticket(publishedId, publishedProject, writerId, "SRC-11");
        Ticket missingKeyAndNoReason =
                needsUpdateTicket(missingKeyAndNoReasonId, missingProject, writerId, "SRC-12", movedAt);
        Ticket nullReasonRow = needsUpdateTicket(nullReasonRowId, projectA, null, "SRC-13", movedAt);

        List<UUID> requestedIds =
                List.of(unknownId, withKeyAndReasonId, publishedId, missingKeyAndNoReasonId, nullReasonRowId);
        List<UUID> needsUpdateIds = List.of(withKeyAndReasonId, missingKeyAndNoReasonId, nullReasonRowId);
        Set<UUID> projectIds = Set.of(projectA, missingProject);

        when(tickets.findAllById(requestedIds))
                .thenReturn(List.of(withKeyAndReason, published, missingKeyAndNoReason, nullReasonRow));
        when(tickets.findProjectManagerIdsByProjectIds(projectIds))
                .thenReturn(List.of(projectManager(projectA, managerId)));
        when(tickets.findProjectKeys(projectIds))
                .thenReturn(List.of(projectKey(projectA, "HELP"), projectKey(missingProject, null)));
        when(decisions.findNewestNeedsUpdateReasons(needsUpdateIds))
                .thenReturn(List.of(reason(withKeyAndReasonId, "Outdated steps"), reason(nullReasonRowId, null)));

        List<NeedsUpdateNotice> result = notices.of(requestedIds, movedAt);

        assertThat(result)
                .containsExactly(
                        new NeedsUpdateNotice(
                                withKeyAndReasonId,
                                "SRC-10",
                                "Login restored",
                                "HELP",
                                writerId,
                                Set.of(managerId),
                                "Outdated steps",
                                movedAt),
                        new NeedsUpdateNotice(
                                missingKeyAndNoReasonId,
                                "SRC-12",
                                "Login restored",
                                null,
                                writerId,
                                Set.of(),
                                null,
                                movedAt),
                        new NeedsUpdateNotice(
                                nullReasonRowId,
                                "SRC-13",
                                "Login restored",
                                "HELP",
                                null,
                                Set.of(managerId),
                                null,
                                movedAt));
    }

    @Test
    void skipsBatchQueriesWhenNoTicketNeedsUpdate() {
        UUID publishedId = UUID.randomUUID();
        UUID unknownId = UUID.randomUUID();
        Instant movedAt = Instant.parse("2026-12-09T01:00:00Z");
        Ticket published = ticket(publishedId, UUID.randomUUID(), UUID.randomUUID(), "SRC-20");

        when(tickets.findAllById(List.of(publishedId, unknownId))).thenReturn(List.of(published));

        List<NeedsUpdateNotice> result = notices.of(List.of(publishedId, unknownId), movedAt);

        assertThat(result).isEmpty();
        verify(tickets, never()).findProjectManagerIdsByProjectIds(any());
        verify(tickets, never()).findProjectKeys(any());
        verifyNoInteractions(decisions);
    }

    private static Ticket needsUpdateTicket(UUID id, UUID projectId, UUID writerId, String key, Instant movedAt) {
        Ticket ticket = ticket(id, projectId, writerId, key);
        ticket.moveTo(TicketStatus.NEEDS_UPDATE, movedAt);
        return ticket;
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
