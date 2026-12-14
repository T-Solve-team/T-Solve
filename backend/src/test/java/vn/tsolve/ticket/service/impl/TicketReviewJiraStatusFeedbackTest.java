package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.StatusFeedback;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.mapper.TicketReviewMapper;
import vn.tsolve.ticket.repository.SolutionUseRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketEvidenceRepository;
import vn.tsolve.ticket.repository.TicketReportRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.IssueTicketRow;
import vn.tsolve.ticket.service.TicketOpenAccess;

/** Every branch of the member part of the Jira review feedback (ticket-review AC-009.13). */
class TicketReviewJiraStatusFeedbackTest {

    private static final UUID PROJECT = new UUID(0, 10);
    private static final UUID TICKET = new UUID(0, 20);
    private static final UUID MANAGER = new UUID(0, 30);
    private static final Feedback SIGNAL = new Feedback(null, "Low helpful rate: 2 of 6");
    private static final Feedback WITHDRAWAL = new Feedback(MANAGER, null);

    static Stream<Arguments> statuses() {
        return Stream.of(
                // status of the issue's ticket, open new version, NEEDS_UPDATE rows, UNPUBLISH rows, expected
                Arguments.of(null, false, List.of(), List.of(), null),
                Arguments.of(TicketStatus.PUBLISHED, false, List.of(), List.of(), null),
                Arguments.of(
                        TicketStatus.NEEDS_UPDATE,
                        false,
                        List.of(SIGNAL),
                        List.of(),
                        new StatusFeedback("NEEDS_UPDATE", null, "Low helpful rate: 2 of 6")),
                Arguments.of(TicketStatus.NEEDS_UPDATE, false, List.of(), List.of(), null),
                Arguments.of(
                        TicketStatus.UNPUBLISHED,
                        true,
                        List.of(),
                        List.of(WITHDRAWAL),
                        new StatusFeedback("NEW_VERSION_OPEN", null, null)),
                Arguments.of(
                        TicketStatus.UNPUBLISHED,
                        false,
                        List.of(),
                        List.of(WITHDRAWAL),
                        new StatusFeedback("UNPUBLISHED", MANAGER, null)),
                Arguments.of(TicketStatus.UNPUBLISHED, false, List.of(), List.of(), null));
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void answersByTheStatusOfTheIssuesTicket_AC_009_13(
            TicketStatus status,
            boolean openVersion,
            List<Feedback> needsUpdate,
            List<Feedback> unpublish,
            StatusFeedback expected) {
        TicketRepository tickets = mock(TicketRepository.class);
        when(tickets.findIssueTickets(eq(PROJECT), eq("OPS-1"), any()))
                .thenReturn(status == null ? List.of() : List.of(row(status)));
        when(tickets.hasOpenVersion(TICKET)).thenReturn(openVersion);
        when(tickets.findLatestNeedsUpdate(eq(TICKET), any())).thenReturn(needsUpdate);
        when(tickets.findLatestUnpublish(eq(TICKET), any())).thenReturn(unpublish);
        var reads = new TicketReviewReadServiceImpl(
                tickets,
                mock(TicketEvidenceRepository.class),
                mock(TicketDecisionRepository.class),
                mock(TicketReportRepository.class),
                mock(SolutionUseRepository.class),
                mock(TicketReviewMapper.class),
                mock(TicketOpenAccess.class));

        assertThat(reads.jiraStatusFeedback(PROJECT, "OPS-1")).isEqualTo(Optional.ofNullable(expected));
    }

    private static IssueTicketRow row(TicketStatus status) {
        return new IssueTicketRow() {
            @Override
            public UUID getId() {
                return TICKET;
            }

            @Override
            public TicketStatus getStatus() {
                return status;
            }
        };
    }
}
