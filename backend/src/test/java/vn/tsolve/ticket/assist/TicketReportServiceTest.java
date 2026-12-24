package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails.FieldError;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketReport;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.event.TicketsPublishedEvent;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketReportRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.impl.TicketReportServiceImpl;
import vn.tsolve.ticket.service.impl.TicketTransitions;

/** Cross-module Needs update / Still right transitions through TicketTransitions (AC-012.4). */
class TicketReportServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T04:00:00Z");
    private static final UUID REVIEWER = new UUID(12, 1);
    private static final UUID PROJECT = new UUID(12, 2);

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketReportRepository reports = mock(TicketReportRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final TicketOpenAccess openAccess = mock(TicketOpenAccess.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TicketReportServiceImpl service = new TicketReportServiceImpl(
            tickets, reports, decisions, openAccess, new TicketTransitions(events), Clock.fixed(NOW, ZoneOffset.UTC));

    private final List<Ticket> store = new ArrayList<>();

    /** A person is recorded by id; the system by its name, "T-Solve" when none is given. */
    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "NULL, T-Solve, NULL, T-Solve",
                "NULL, NULL, NULL, T-Solve",
                "NULL, '   ', NULL, T-Solve",
                "00000000-0000-000c-0000-000000000001, NULL, 00000000-0000-000c-0000-000000000001, NULL"
            })
    void moveToNeedsUpdateMovesThroughTransitionsAndStoresOneDecisionPerTicket_AC_012_4(
            UUID reviewerId, String actorName, UUID storedId, String storedName) {
        Ticket a = stored(1, TicketStatus.PUBLISHED);
        Ticket b = stored(2, TicketStatus.PUBLISHED);

        List<UUID> moved = service.moveToNeedsUpdate(List.of(a.getId(), b.getId()), reviewerId, actorName, "Signal");

        assertThat(moved).containsExactly(a.getId(), b.getId());
        assertThat(List.of(a, b)).extracting(Ticket::getStatus).containsOnly(TicketStatus.NEEDS_UPDATE);
        assertThat(savedDecisions())
                .extracting("ticketId", "reviewerId", "reviewer", "decision", "feedback", "decidedAt")
                .containsExactly(
                        tuple(a.getId(), storedId, storedName, TicketDecision.Decision.NEEDS_UPDATE, "Signal", NOW),
                        tuple(b.getId(), storedId, storedName, TicketDecision.Decision.NEEDS_UPDATE, "Signal", NOW));
        verify(events).publishEvent(new TicketsNeedUpdateEvent(List.of(a.getId(), b.getId()), NOW));
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
    void moveToNeedsUpdateRejectsMixedBatchWithNonPublishedStatus_AC_012_4(TicketStatus wrong) {
        Ticket published = stored(1, TicketStatus.PUBLISHED);
        Ticket other = stored(2, wrong);

        assertThatThrownBy(() ->
                        service.moveToNeedsUpdate(List.of(published.getId(), other.getId()), null, "T-Solve", "Signal"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");

        assertThat(published.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        assertThat(other.getStatus()).isEqualTo(wrong);
        verify(decisions, never()).saveAll(any());
        verifyNoInteractions(events);
    }

    @Test
    void confirmStillRightMovesToPublishedThroughTransitionsAndStoresOneDecisionPerTicket_AC_012_4() {
        Ticket a = stored(1, TicketStatus.NEEDS_UPDATE);
        Ticket b = stored(2, TicketStatus.NEEDS_UPDATE);

        List<UUID> moved = service.confirmStillRight(List.of(a.getId(), b.getId()), REVIEWER, "Verified on latest env");

        assertThat(moved).containsExactly(a.getId(), b.getId());
        assertThat(List.of(a, b)).extracting(Ticket::getStatus).containsOnly(TicketStatus.PUBLISHED);
        assertThat(savedDecisions())
                .extracting("ticketId", "reviewerId", "reviewer", "decision", "feedback", "decidedAt")
                .containsExactly(
                        tuple(
                                a.getId(),
                                REVIEWER,
                                null,
                                TicketDecision.Decision.STILL_RIGHT,
                                "Verified on latest env",
                                NOW),
                        tuple(
                                b.getId(),
                                REVIEWER,
                                null,
                                TicketDecision.Decision.STILL_RIGHT,
                                "Verified on latest env",
                                NOW));
        verify(events).publishEvent(new TicketsPublishedEvent(List.of(a.getId(), b.getId())));
        verifyNoInteractions(reports);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = "NEEDS_UPDATE", mode = EnumSource.Mode.EXCLUDE)
    void confirmStillRightRejectsMixedBatchWithNonNeedsUpdateStatus_AC_012_4(TicketStatus wrong) {
        Ticket needsUpdate = stored(1, TicketStatus.NEEDS_UPDATE);
        Ticket other = stored(2, wrong);

        assertThatThrownBy(() ->
                        service.confirmStillRight(List.of(needsUpdate.getId(), other.getId()), REVIEWER, "Still valid"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");

        assertThat(needsUpdate.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        assertThat(other.getStatus()).isEqualTo(wrong);
        verify(decisions, never()).saveAll(any());
        verifyNoInteractions(events);
    }

    @Test
    void moveToNeedsUpdateAndStillRightRejectUnknownTicketId_AC_012_4() {
        Ticket published = stored(1, TicketStatus.PUBLISHED);
        UUID missing = new UUID(0, 999);

        assertThatThrownBy(() -> service.moveToNeedsUpdate(List.of(published.getId(), missing), null, "T-Solve", "x"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code")
                .isEqualTo("MSG04");
        assertThatThrownBy(() -> service.confirmStillRight(List.of(missing), REVIEWER, "x"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code")
                .isEqualTo("MSG04");

        assertThat(published.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        verify(decisions, never()).saveAll(any());
        verifyNoInteractions(events);
    }

    @Test
    void reportUsesTheTicketOpenRuleBeforeTheStatus_AC_012_1_AC_012_3_BUG_434() {
        Ticket published = stored(1, TicketStatus.PUBLISHED);
        Ticket unpublished = stored(2, TicketStatus.UNPUBLISHED);
        when(openAccess.mayOpen(REVIEWER, published)).thenReturn(false);
        when(openAccess.mayOpen(REVIEWER, unpublished)).thenReturn(false);

        assertThatThrownBy(() -> service.report(REVIEWER, published.getId(), "Outdated"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.report(REVIEWER, unpublished.getId(), "Outdated"))
                .isInstanceOf(AccessDeniedException.class);

        when(openAccess.mayOpen(REVIEWER, unpublished)).thenReturn(true);
        assertThatThrownBy(() -> service.report(REVIEWER, unpublished.getId(), "Outdated"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verifyNoInteractions(reports, events);
    }

    @Test
    void moveToNeedsUpdateAndConfirmStillRightIgnoreNullOrEmptyBatch_AC_012_4() {
        assertThat(service.moveToNeedsUpdate(null, null, "T-Solve", "x")).isEmpty();
        assertThat(service.moveToNeedsUpdate(List.of(), null, "T-Solve", "x")).isEmpty();
        assertThat(service.confirmStillRight(null, REVIEWER, "x")).isEmpty();
        assertThat(service.confirmStillRight(List.of(), REVIEWER, "x")).isEmpty();
        verifyNoInteractions(tickets, decisions, events);
    }

    @Test
    void reportRejectsInvalidReasonAndMissingTicket_AC_012_1() {
        for (String bad : java.util.Arrays.asList(null, "   ")) {
            assertThatThrownBy(() -> service.report(REVIEWER, new UUID(0, 1), bad))
                    .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                            .extracting(FieldError::field, FieldError::code)
                            .containsExactly(tuple("reason", "MSG01")));
        }
        assertThatThrownBy(() -> service.report(REVIEWER, new UUID(0, 1), "😀".repeat(1001)))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .extracting(FieldError::field, FieldError::code)
                        .containsExactly(tuple("reason", "MSG02")));
        verifyNoInteractions(tickets, openAccess, reports, decisions, events);

        when(tickets.lockForReview(List.of(new UUID(0, 999)))).thenReturn(List.of());
        assertThatThrownBy(() -> service.report(REVIEWER, new UUID(0, 999), "Outdated"))
                .isInstanceOf(NotFoundException.class)
                .extracting("code")
                .isEqualTo("MSG04");
        verifyNoInteractions(openAccess, reports, decisions, events);
    }

    @Test
    void reportStoresTheReportWhenTheCallerMayOpenThePublishedTicket_AC_012_1() {
        Ticket published = stored(1, TicketStatus.PUBLISHED);
        when(openAccess.mayOpen(REVIEWER, published)).thenReturn(true);

        service.report(REVIEWER, published.getId(), "  Outdated  ");

        assertThat(published.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        ArgumentCaptor<TicketReport> report = ArgumentCaptor.forClass(TicketReport.class);
        verify(reports).save(report.capture());
        assertThat(report.getValue().getTicketId()).isEqualTo(published.getId());
        assertThat(report.getValue().getReporterId()).isEqualTo(REVIEWER);
        assertThat(report.getValue().getReason()).isEqualTo("Outdated");
        assertThat(report.getValue().getReportedAt()).isEqualTo(NOW);
        verify(decisions).save(any());
        verify(events).publishEvent(new TicketsNeedUpdateEvent(List.of(published.getId()), NOW));
    }

    @SuppressWarnings("unchecked")
    private List<TicketDecision> savedDecisions() {
        ArgumentCaptor<List<TicketDecision>> saved = ArgumentCaptor.forClass(List.class);
        verify(decisions).saveAll(saved.capture());
        return saved.getValue();
    }

    private Ticket stored(long id, TicketStatus status) {
        Ticket ticket = Ticket.imported(
                "REPORT-" + id,
                PROJECT,
                TicketSource.SOLUTION_FORM,
                null,
                "Title",
                null,
                null,
                null,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
        ReflectionTestUtils.setField(ticket, "id", new UUID(0, id));
        ReflectionTestUtils.setField(ticket, "status", status);
        store.add(ticket);
        when(tickets.lockForReview(anyCollection())).thenAnswer(call -> {
            Collection<UUID> ids = call.getArgument(0);
            return store.stream().filter(t -> ids.contains(t.getId())).toList();
        });
        return ticket;
    }
}
