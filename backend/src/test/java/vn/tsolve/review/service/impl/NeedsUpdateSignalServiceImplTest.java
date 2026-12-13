package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.review.event.TicketRatingChangedEvent;
import vn.tsolve.review.service.NeedsUpdateSignalService;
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

    @Test
    void movesTicketWhenHelpfulRateIsBelowThresholdAtMinRatings_AC_017_1_AC_017_3() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, UUID.randomUUID());
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(6, 2));

        service.check(ticketId);

        verify(ticketReports).moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", "Low helpful rate: 2 of 6");
        verifyNoInteractions(wrongMarks);
    }

    @Test
    void doesNotMoveTicketAtExactRateOrBelowMinRatings_AC_017_1_E10() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, UUID.randomUUID());
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());

        // Exact rate: 3 of 6 = 0.5 (must be strictly below 0.5).
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(6, 3));
        service.check(ticketId);

        // Count below minimum: 0 of 4 (min is 5).
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(4, 0));
        service.check(ticketId);

        verifyNoInteractions(ticketReports);
    }

    @Test
    void movesTicketWhenDistinctWrongMarksReachThreshold_AC_017_2_AC_017_3_E10_E14() {
        UUID ticketId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, UUID.randomUUID());
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(0, 0));
        Instant expectedSince = NOW.minus(Duration.ofDays(30));

        // Same Resolver marking twice yields one distinct Resolver (below threshold 2).
        UUID resolverOne = UUID.randomUUID();
        when(wrongMarks.distinctResolvers(ticketId, expectedSince)).thenReturn(Set.of(resolverOne));
        service.check(ticketId);
        verifyNoInteractions(ticketReports);

        // Two distinct Resolvers reaches threshold 2 ("at least").
        UUID resolverTwo = UUID.randomUUID();
        when(wrongMarks.distinctResolvers(ticketId, expectedSince)).thenReturn(Set.of(resolverOne, resolverTwo));
        service.check(ticketId);

        verify(ticketReports)
                .moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", "Marked wrong by 2 Resolvers in 30 days");
    }

    @Test
    void appliesPartialProjectThresholdsOverEnvironmentDefaults_AC_017_5_AC_017_8_E13() {
        UUID ticketId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        Ticket ticket = publishedTicket(ticketId, projectId);
        when(tickets.lockForReview(List.of(ticketId))).thenReturn(List.of(ticket));
        when(tickets.findLastStillRightAt(ticketId)).thenReturn(Optional.empty());

        // Project overrides only minRatings (3) and wrongDays (14); helpfulRate (0.5) and wrongMarks (2) come from
        // defaults.
        when(thresholds.of(projectId))
                .thenReturn(new ProjectThresholds(Optional.empty(), Optional.of(3), Optional.empty(), Optional.of(14)));

        // Rating check: 1 of 3 < 0.5 (default rate) with 3 >= 3 (Project minRatings).
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(3, 1));
        service.check(ticketId);
        verify(ticketReports).moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", "Low helpful rate: 1 of 3");

        // Wrong-mark check: uses 14 days (Project) and 2 marks (default).
        when(tickets.countRatingsAfter(ticketId, Instant.EPOCH)).thenReturn(counts(2, 0));
        Instant expectedWindowStart = NOW.minus(Duration.ofDays(14));
        when(wrongMarks.distinctResolvers(ticketId, expectedWindowStart))
                .thenReturn(Set.of(UUID.randomUUID(), UUID.randomUUID()));
        service.check(ticketId);
        verify(ticketReports)
                .moveToNeedsUpdate(List.of(ticketId), null, "T-Solve", "Marked wrong by 2 Resolvers in 14 days");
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
    void ignoresMissingOrNonPublishedTicket_AC_017_4() {
        UUID missingId = UUID.randomUUID();
        when(tickets.lockForReview(List.of(missingId))).thenReturn(List.of());
        service.check(missingId);

        UUID unpublishedId = UUID.randomUUID();
        Ticket unpublished = publishedTicket(unpublishedId, UUID.randomUUID());
        unpublished.moveTo(TicketStatus.UNPUBLISHED, NOW);
        when(tickets.lockForReview(List.of(unpublishedId))).thenReturn(List.of(unpublished));
        service.check(unpublishedId);

        verify(tickets, never()).findLastStillRightAt(any());
        verify(tickets, never()).countRatingsAfter(any(), any());
        verifyNoInteractions(ticketReports, wrongMarks);
    }

    @Test
    void listenerCatchesCheckFailureAndLogsOnlyTicketUuid_AC_017_7() {
        NeedsUpdateSignalService delegate = mock(NeedsUpdateSignalService.class);
        UUID ticketId = UUID.randomUUID();
        doThrow(new IllegalStateException("secret-ticket-text")).when(delegate).check(eq(ticketId));

        NeedsUpdateSignalListener listener = new NeedsUpdateSignalListener(delegate);
        Logger logger = (Logger) LoggerFactory.getLogger(NeedsUpdateSignalListener.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            listener.onRatingChanged(new TicketRatingChangedEvent(ticketId));
            listener.onSuggestionMarkedWrong(new SuggestionMarkedWrongEvent(ticketId));
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).hasSize(2).allSatisfy(entry -> {
            assertThat(entry.getFormattedMessage()).contains(ticketId.toString());
            assertThat(entry.getFormattedMessage()).contains("IllegalStateException");
            assertThat(entry.getFormattedMessage()).doesNotContain("secret-ticket-text");
            assertThat(entry.getThrowableProxy()).isNull();
        });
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
