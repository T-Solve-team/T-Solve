package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.identity.exception.ScopeAccessDeniedException;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.exception.InvalidIssueKeyException;
import vn.tsolve.ticket.exception.SolutionNotUsableException;
import vn.tsolve.ticket.repository.SolutionUseRepository;
import vn.tsolve.ticket.repository.SolutionUseRepository.IssueUse;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.impl.SolutionUseServiceImpl;

@ExtendWith(MockitoExtension.class)
class SolutionUseServiceTest {

    private static final String ISSUE_KEY = "TASK-40";
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID PUBLIC_ID = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-10T09:00:00Z");

    @Mock
    private TicketRepository tickets;

    @Mock
    private SolutionUseRepository uses;

    @Mock
    private TicketOpenAccess access;

    @Mock
    private Ticket ticket;

    private SolutionUseServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SolutionUseServiceImpl(tickets, uses, access, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"})
    void recordsAnAccessibleSolutionWithTheStoredIdAndCurrentTime_AC_014_1(TicketStatus status) {
        foundTicket(status);
        when(ticket.getId()).thenReturn(TICKET_ID);
        when(access.mayOpen(ACCOUNT_ID, ticket)).thenReturn(true);

        service.recordResolverUse(ISSUE_KEY, PUBLIC_ID, ACCOUNT_ID);

        verify(uses).upsertResolverUse(ISSUE_KEY, TICKET_ID, ACCOUNT_ID, NOW);
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"},
            mode = EnumSource.Mode.EXCLUDE)
    void rejectsAnUnusableStatusOfAnOpenableTicket_AC_014_2(TicketStatus status) {
        foundTicket(status);
        when(access.mayOpen(ACCOUNT_ID, ticket)).thenReturn(true);

        assertThatThrownBy(() -> service.recordResolverUse(ISSUE_KEY, PUBLIC_ID, ACCOUNT_ID))
                .isInstanceOfSatisfying(SolutionNotUsableException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(uses);
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"},
            mode = EnumSource.Mode.EXCLUDE)
    void checksScopeBeforeStatusSoTheStatusDoesNotLeak_AC_014_2(TicketStatus status) {
        foundTicket(status);

        assertThatThrownBy(() -> service.recordResolverUse(ISSUE_KEY, PUBLIC_ID, ACCOUNT_ID))
                .isInstanceOf(ScopeAccessDeniedException.class);
        verifyNoInteractions(uses);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "KEY-123456789012345678901234567890123456789012345678"})
    void rejectsAMissingBlankOrTooLongIssueKeyWithoutReading_AC_014_1_BUG_439(String issueKey) {
        assertThatThrownBy(() -> service.recordResolverUse(issueKey, PUBLIC_ID, ACCOUNT_ID))
                .isInstanceOfSatisfying(InvalidIssueKeyException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(error.getCode()).isEqualTo("MSG06");
                });
        verifyNoInteractions(tickets, access, uses);
    }

    @Test
    void acceptsAnIssueKeyOfFiftyCharacters_AC_014_1_BUG_439() {
        foundTicket(TicketStatus.PUBLISHED);
        when(access.mayOpen(ACCOUNT_ID, ticket)).thenReturn(true);
        String issueKey = "K".repeat(50);

        service.recordResolverUse(issueKey, PUBLIC_ID, ACCOUNT_ID);

        verify(uses).upsertResolverUse(issueKey, ticket.getId(), ACCOUNT_ID, NOW);
    }

    @Test
    void rejectsAnUnknownSolutionAsNotFound_AC_014_2() {
        assertThatThrownBy(() -> service.recordResolverUse(ISSUE_KEY, PUBLIC_ID, ACCOUNT_ID))
                .isInstanceOf(NotFoundException.class);
        verifyNoInteractions(access, uses);
    }

    @Test
    void rejectsAnInaccessibleSolutionWithoutWriting_AC_014_2() {
        foundTicket(TicketStatus.PUBLISHED);

        assertThatThrownBy(() -> service.recordResolverUse(ISSUE_KEY, PUBLIC_ID, ACCOUNT_ID))
                .isInstanceOfSatisfying(ScopeAccessDeniedException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getCode()).isEqualTo("MSG08");
                });
        verify(access).mayOpen(ACCOUNT_ID, ticket);
        verifyNoInteractions(uses);
    }

    @Test
    void returnsAnEmptyMapWithoutQueryingForNoIssues_AC_014_4() {
        assertThat(service.forIssues(List.of())).isEmpty();
        verifyNoInteractions(uses);
    }

    @Test
    void returnsResolverUsesMappedByIssueKey_AC_014_4() {
        IssueUse row = new IssueUse() {
            @Override
            public String getIssueKey() {
                return ISSUE_KEY;
            }

            @Override
            public UUID getTicketPublicId() {
                return PUBLIC_ID;
            }

            @Override
            public UUID getAccountId() {
                return ACCOUNT_ID;
            }

            @Override
            public Instant getUsedAt() {
                return NOW;
            }
        };
        when(uses.findResolverUses(List.of(ISSUE_KEY))).thenReturn(List.of(row));

        assertThat(service.forIssues(List.of(ISSUE_KEY)))
                .isEqualTo(Map.of(ISSUE_KEY, new SolutionUse(PUBLIC_ID, ACCOUNT_ID, NOW)));
    }

    @Test
    void returnsTheTitleOfAnAccessiblePublishedSolution_AC_014_6() {
        foundTicket(TicketStatus.PUBLISHED);
        when(access.mayOpen(ACCOUNT_ID, ticket)).thenReturn(true);
        when(ticket.getTitle()).thenReturn("Reset the connection");

        assertThat(service.publishedTitle(ACCOUNT_ID, PUBLIC_ID)).contains("Reset the connection");
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
    void omitsAnyNonPublishedSolution_AC_014_6(TicketStatus status) {
        foundTicket(status);

        assertThat(service.publishedTitle(ACCOUNT_ID, PUBLIC_ID)).isEmpty();
        verifyNoInteractions(access);
    }

    @Test
    void omitsAnInaccessibleOrUnknownPublishedSolution_AC_014_6() {
        foundTicket(TicketStatus.PUBLISHED);

        assertThat(service.publishedTitle(ACCOUNT_ID, PUBLIC_ID)).isEmpty();
        assertThat(service.publishedTitle(ACCOUNT_ID, TICKET_ID)).isEmpty();
        verify(access).mayOpen(ACCOUNT_ID, ticket);
    }

    @Test
    void recordsAutomaticUseWithStoredIdAndCurrentTime_AC_014_3() {
        when(tickets.findForReviewDetail(PUBLIC_ID)).thenReturn(Optional.of(ticket));
        when(ticket.getId()).thenReturn(TICKET_ID);

        service.recordAutomaticUse(ISSUE_KEY, PUBLIC_ID);

        verify(uses).insertAutomaticUse(ISSUE_KEY, TICKET_ID, NOW);
        verifyNoInteractions(access);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void skipsAutomaticUseWhenTicketNoLongerExistsAndLogsIdsOnly_AC_014_3(CapturedOutput output) {
        service.recordAutomaticUse(ISSUE_KEY, PUBLIC_ID);

        verifyNoInteractions(access, uses);
        assertThat(output.getAll()).contains(ISSUE_KEY, PUBLIC_ID.toString());
    }

    static Stream<Arguments> unusableAutomaticUses() {
        return Stream.of(
                Arguments.of(null, PUBLIC_ID),
                Arguments.of("", PUBLIC_ID),
                Arguments.of("   ", PUBLIC_ID),
                Arguments.of("KEY-123456789012345678901234567890123456789012345678", PUBLIC_ID),
                Arguments.of(ISSUE_KEY, null));
    }

    @ParameterizedTest
    @MethodSource("unusableAutomaticUses")
    void ignoresAnUnusableIssueKeyOrNoBestTicketOnAutomaticUse_AC_014_3(String issueKey, UUID ticketId) {
        service.recordAutomaticUse(issueKey, ticketId);

        verifyNoInteractions(tickets, access, uses);
    }

    private void foundTicket(TicketStatus status) {
        when(tickets.findForReviewDetail(PUBLIC_ID)).thenReturn(Optional.of(ticket));
        // lenient: a refused scope check never reads the status
        lenient().when(ticket.getStatus()).thenReturn(status);
    }
}
