package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.RatingCounts;
import vn.tsolve.ticket.service.TicketReportService;

class NeedsUpdateSignalServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    private TicketRepository tickets;
    private TicketReportService ticketReports;
    private NeedsUpdateThresholds thresholds;
    private SuggestionWrongMarks wrongMarks;
    private NeedsUpdateDefaults defaults;
    private NeedsUpdateSignalServiceImpl service;

    @BeforeEach
    void setUp() {
        tickets = mock(TicketRepository.class);
        ticketReports = mock(TicketReportService.class);
        thresholds = mock(NeedsUpdateThresholds.class);
        wrongMarks = mock(SuggestionWrongMarks.class);
        defaults = new NeedsUpdateDefaults(new BigDecimal("0.5"), 5, 2, 30);
        service = new NeedsUpdateSignalServiceImpl(
                tickets, ticketReports, thresholds, defaults, wrongMarks, Clock.fixed(NOW, ZoneOffset.UTC));

        when(thresholds.of(any())).thenReturn(ProjectThresholds.EMPTY);
        when(wrongMarks.distinctResolvers(any(), any())).thenReturn(Set.of());
    }

    @ParameterizedTest
    @MethodSource("lowHelpfulRateCases")
    void movesTicketOnLowHelpfulRateWithoutCheckingWrongMarks_AC_017_1_AC_017_3_AC_017_5_AC_017_8_E13(
            ProjectThresholds projectThresholds, RatingCounts ratings, String expectedReason) {
        UUID ticketId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, projectId);
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());
        when(thresholds.of(projectId)).thenReturn(projectThresholds);
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(ratings);

        service.check(ticketId);

        verify(ticketReports).moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", expectedReason);
        verifyNoInteractions(wrongMarks);
    }

    private static Stream<Arguments> lowHelpfulRateCases() {
        return Stream.of(
                Arguments.of(ProjectThresholds.EMPTY, counts(6, 2), "Low helpful rate: 2 of 6"),
                Arguments.of(
                        new ProjectThresholds(Optional.empty(), Optional.of(3), Optional.empty(), Optional.of(14)),
                        counts(3, 1),
                        "Low helpful rate: 1 of 3"));
    }

    @ParameterizedTest
    @MethodSource("wrongMarkCases")
    void movesTicketOnWrongMarksThresholdUsingEffectiveWindow_AC_017_2_AC_017_3_AC_017_5_AC_017_8_E10_E13_E14(
            ProjectThresholds projectThresholds,
            Optional<Instant> lastStillRightAt,
            RatingCounts ratings,
            Instant expectedMarkSince,
            String expectedReason) {
        UUID ticketId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, projectId);
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(lastStillRightAt);
        when(thresholds.of(projectId)).thenReturn(projectThresholds);
        when(tickets.countRatingsAfter(ticketId, lastStillRightAt.orElse(Instant.EPOCH)))
                .thenReturn(ratings);
        when(wrongMarks.distinctResolvers(ticketId, expectedMarkSince))
                .thenReturn(Set.of(UUID.randomUUID(), UUID.randomUUID()));

        service.check(ticketId);

        verify(wrongMarks).distinctResolvers(ticketId, expectedMarkSince);
        verify(ticketReports).moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", expectedReason);
    }

    private static Stream<Arguments> wrongMarkCases() {
        Instant recentStillRight = NOW.minus(Duration.ofDays(5));
        return Stream.of(
                Arguments.of(
                        ProjectThresholds.EMPTY,
                        Optional.empty(),
                        counts(0, 0),
                        NOW.minus(Duration.ofDays(30)),
                        "Marked wrong by 2 Resolvers in 30 days"),
                Arguments.of(
                        new ProjectThresholds(Optional.empty(), Optional.of(3), Optional.empty(), Optional.of(14)),
                        Optional.empty(),
                        counts(2, 0),
                        NOW.minus(Duration.ofDays(14)),
                        "Marked wrong by 2 Resolvers in 14 days"),
                Arguments.of(
                        null,
                        Optional.of(recentStillRight),
                        null,
                        recentStillRight,
                        "Marked wrong by 2 Resolvers in 30 days"));
    }

    @ParameterizedTest
    @MethodSource("belowThresholdCases")
    void doesNotMovePublishedTicketBelowThresholds_AC_017_1_AC_017_2_E10_E14(
            RatingCounts ratings, Set<UUID> resolvers) {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, UUID.randomUUID());
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(ratings);
        when(wrongMarks.distinctResolvers(ticketId, NOW.minus(Duration.ofDays(30))))
                .thenReturn(resolvers);

        service.check(ticketId);

        verifyNoInteractions(ticketReports);
    }

    private static Stream<Arguments> belowThresholdCases() {
        return Stream.of(
                Arguments.of(counts(6, 3), Set.of()),
                Arguments.of(counts(4, 0), Set.of()),
                Arguments.of(counts(0, 0), Set.of(UUID.randomUUID())),
                Arguments.of(counts(5, 5), null));
    }

    @Test
    void standInThresholdsAndWrongMarksReturnEmpty_AC_017_6_AC_017_8() {
        NeedsUpdateThresholds standInThresholds = projectId -> ProjectThresholds.EMPTY;
        SuggestionWrongMarks standInMarks = (ticketId, since) -> Set.of();

        assertThat(standInThresholds.of(UUID.randomUUID())).isEqualTo(ProjectThresholds.EMPTY);
        assertThat(standInMarks.distinctResolvers(UUID.randomUUID(), Instant.EPOCH))
                .isEmpty();

        NeedsUpdateSignalServiceImpl withStandIns = new NeedsUpdateSignalServiceImpl(
                tickets, ticketReports, standInThresholds, defaults, standInMarks, Clock.fixed(NOW, ZoneOffset.UTC));
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, UUID.randomUUID());
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(5, 5));

        withStandIns.check(ticketId);

        verifyNoInteractions(ticketReports);
    }

    @Test
    void ignoresNullTicketId_AC_017_4() {
        service.check(null);

        verifyNoInteractions(tickets, ticketReports, thresholds, wrongMarks);
    }

    @ParameterizedTest
    @MethodSource("ignoredTicketRows")
    void ignoresMissingOrNonPublishedTicket_AC_017_4(UUID ticketId, List<Ticket> locked) {
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(locked);

        service.check(ticketId);

        verify(tickets, never()).findLastStillRightAt(any());
        verify(tickets, never()).countRatingsAfter(any(), any());
        verifyNoInteractions(ticketReports, wrongMarks);
    }

    private static Stream<Arguments> ignoredTicketRows() {
        UUID missingId = UUID.randomUUID();
        UUID unpublishedId = UUID.randomUUID();
        Ticket unpublished = publishedTicket(unpublishedId, UUID.randomUUID());
        unpublished.moveTo(TicketStatus.UNPUBLISHED, NOW);
        return Stream.of(Arguments.of(missingId, List.of()), Arguments.of(unpublishedId, List.of(unpublished)));
    }

    private static Ticket publishedTicket(UUID ticketId, UUID projectId) {
        Ticket ticket = Ticket.imported(
                "KEY-1",
                projectId,
                TicketSource.JIRA_IMPORT,
                null,
                "Title",
                "Description",
                "Writer",
                null,
                new Ticket.Solution("Symptoms", "Root cause", "Steps", null, null));
        ReflectionTestUtils.setField(ticket, "id", ticketId);
        return ticket;
    }

    private static RatingCounts counts(long total, long helpful) {
        return new RatingCounts() {
            @Override
            public long getTotal() {
                return total;
            }

            @Override
            public long getHelpful() {
                return helpful;
            }
        };
    }
}
