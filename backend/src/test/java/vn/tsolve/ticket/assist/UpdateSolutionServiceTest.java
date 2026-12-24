package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails.FieldError;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.ticket.dto.TicketDraftRequest;
import vn.tsolve.ticket.dto.TicketVersionCreated;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.event.TicketsUnpublishedEvent;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.Placement;
import vn.tsolve.ticket.service.impl.ReviewCalendar;
import vn.tsolve.ticket.service.impl.TicketTransitions;
import vn.tsolve.ticket.service.impl.UpdateSolutionServiceImpl;

/** Update Solution lifecycle: start, save, submit, abandon, and rejection hook (STORY-013). */
class UpdateSolutionServiceTest {

    // 18:00 UTC on 2026-12-08 is 2026-12-09 in Vietnam time.
    private static final Instant NOW = Instant.parse("2026-12-08T18:00:00Z");
    private static final LocalDate VIETNAM_TODAY = LocalDate.of(2026, 12, 9);
    private static final UUID PROJECT = new UUID(13, 1);
    private static final UUID CALLER = new UUID(13, 10);
    private static final UUID OTHER = new UUID(13, 11);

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

    @ParameterizedTest
    @MethodSource("startActors")
    void startCreatesDraftUnpublishesOldAndAudits_AC_013_3_AC_013_4(
            UUID writerId, UUID assigneeId, boolean manager, String callerName, String expectedWriter) {
        Ticket old = ticket(1, TicketStatus.NEEDS_UPDATE, TicketSource.SOLUTION_FORM, null);
        ReflectionTestUtils.setField(old, "writerId", writerId);
        ReflectionTestUtils.setField(old, "updateAssigneeId", assigneeId);
        ReflectionTestUtils.setField(old, "version", 2);
        lock(old);
        when(tickets.findPlacement(PROJECT)).thenReturn(Optional.of(placement()));
        when(tickets.isProjectManager(PROJECT, CALLER)).thenReturn(true);
        when(tickets.findMaxVersionByTicketId("KAN-1")).thenReturn(3);
        UUID draftId = new UUID(13, 99);
        when(tickets.saveAndFlush(any(Ticket.class))).thenAnswer(call -> {
            Ticket saved = call.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", draftId);
            return saved;
        });

        TicketVersionCreated created = service.start(CALLER, callerName, manager, old.getId());

        assertThat(created).isEqualTo(new TicketVersionCreated(draftId));
        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(tickets).saveAndFlush(saved.capture());
        Ticket draft = saved.getValue();
        assertThat(draft.getSource()).isEqualTo(TicketSource.UPDATE);
        assertThat(draft.getStatus()).isEqualTo(TicketStatus.DRAFT);
        assertThat(draft.getVersion()).isEqualTo(4);
        assertThat(draft.getReplacesTicketId()).isEqualTo(old.getId());
        assertThat(draft.getWriter()).isEqualTo(expectedWriter);
        assertThat(draft.getWriterId()).isEqualTo(CALLER);
        assertThat(old.getStatus()).isEqualTo(TicketStatus.UNPUBLISHED);
        verify(events).publishEvent(new TicketsUnpublishedEvent(List.of(old.getId())));
        ArgumentCaptor<TicketDecision> decision = ArgumentCaptor.forClass(TicketDecision.class);
        verify(decisions).save(decision.capture());
        assertThat(decision.getValue())
                .extracting("ticketId", "reviewerId", "decision")
                .containsExactly(old.getId(), CALLER, TicketDecision.Decision.UNPUBLISH);
        verify(audit)
                .record(
                        AuditAction.SOLUTION_VERSION_CHANGE,
                        "TICKET",
                        draftId,
                        Map.of(
                                "step",
                                "CREATE",
                                "ticketId",
                                draftId.toString(),
                                "replacesTicketId",
                                old.getId().toString()));
    }

    static Stream<Arguments> startActors() {
        String over255 = "N".repeat(260);
        return Stream.of(
                Arguments.of(CALLER, null, false, "An", "An"),
                Arguments.of(OTHER, CALLER, false, null, null),
                Arguments.of(OTHER, null, true, over255, "N".repeat(255)));
    }

    @Test
    void refusesToStartFromAMissingTicket_AC_013_3() {
        assertThatThrownBy(() -> service.start(CALLER, "An", false, new UUID(9, 9)))
                .isInstanceOf(NotFoundException.class)
                .extracting("code")
                .isEqualTo("MSG04");
        verifyNoInteractions(events, decisions, audit);
    }

    static Stream<Arguments> callersWithoutUpdateAccess() {
        return Stream.of(
                Arguments.of(false, Optional.of(placement()), true),
                Arguments.of(true, Optional.empty(), true),
                Arguments.of(true, Optional.of(placement()), false));
    }

    @ParameterizedTest
    @MethodSource("callersWithoutUpdateAccess")
    void refusesToStartForAnAccountWithoutUpdateAccess_AC_013_3(
            boolean manager, Optional<Placement> placement, boolean managesProject) {
        Ticket old = ticket(1, TicketStatus.NEEDS_UPDATE, TicketSource.SOLUTION_FORM, null);
        ReflectionTestUtils.setField(old, "writerId", OTHER);
        lock(old);
        when(tickets.findPlacement(PROJECT)).thenReturn(placement);
        when(tickets.isProjectManager(PROJECT, CALLER)).thenReturn(managesProject);

        assertThatThrownBy(() -> service.start(CALLER, "An", manager, old.getId()))
                .isInstanceOf(AccessDeniedException.class);
        verify(tickets, never()).saveAndFlush(any());
        verifyNoInteractions(events, decisions, audit);
    }

    @ParameterizedTest
    @CsvSource({"PUBLISHED, false", "NEEDS_UPDATE, true"})
    void refusesToStartUnlessTheTicketNeedsAnUpdateAndHasNoOpenVersion_AC_013_3(
            TicketStatus status, boolean openVersion) {
        Ticket old = ticket(1, status, TicketSource.SOLUTION_FORM, null);
        ReflectionTestUtils.setField(old, "writerId", CALLER);
        lock(old);
        when(tickets.hasOpenVersion(old.getId())).thenReturn(openVersion);

        assertThatThrownBy(() -> service.start(CALLER, "An", false, old.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verify(tickets, never()).saveAndFlush(any());
        verifyNoInteractions(events, decisions, audit);
    }

    /** A start that the open version index catches answers MSG06; any other database error is rethrown as it is. */
    static Stream<Arguments> databaseErrorsOfAStart() {
        Throwable index = new RuntimeException("duplicate uq_ticket_open_version");
        DataIntegrityViolationException other = new DataIntegrityViolationException("other constraint");
        return Stream.of(
                Arguments.of(
                        new DataIntegrityViolationException(null, new RuntimeException(null, index)),
                        BusinessRuleException.class,
                        "MSG06"),
                Arguments.of(other, DataIntegrityViolationException.class, other));
    }

    @ParameterizedTest
    @MethodSource("databaseErrorsOfAStart")
    void answersMsg06OnlyWhenTheOpenVersionIndexCatchesARacedStart_AC_013_3_AC_013_4(
            DataIntegrityViolationException error, Class<? extends Exception> type, Object expected) {
        Ticket old = ticket(1, TicketStatus.NEEDS_UPDATE, TicketSource.SOLUTION_FORM, null);
        ReflectionTestUtils.setField(old, "writerId", CALLER);
        lock(old);
        when(tickets.saveAndFlush(any())).thenThrow(error);

        assertThatThrownBy(() -> service.start(CALLER, "An", false, old.getId()))
                .isInstanceOf(type)
                .extracting(e -> e instanceof CodedException coded ? coded.getCode() : e)
                .isEqualTo(expected);
        verifyNoInteractions(events, decisions, audit);
    }

    static Stream<Arguments> savedDrafts() {
        LocalDate resolved = LocalDate.of(2026, 12, 1);
        Ticket.Solution steps = new Ticket.Solution(null, "R", "St", null, null);
        return Stream.of(
                Arguments.of(
                        TicketStatus.DRAFT,
                        new TicketDraftRequest("  New Title  ", "  ", resolved, "  ", null, " ", " Work ", " Scope "),
                        "New Title",
                        null,
                        resolved,
                        new Ticket.Solution(null, null, null, "Work", "Scope")),
                Arguments.of(
                        TicketStatus.DRAFT,
                        new TicketDraftRequest("   ", "Desc", null, null, "R", "St", null, null),
                        "Title",
                        "Desc",
                        null,
                        steps),
                Arguments.of(
                        TicketStatus.DRAFT,
                        new TicketDraftRequest(null, null, null, null, "R", "St", null, null),
                        "Title",
                        null,
                        null,
                        steps),
                Arguments.of(
                        TicketStatus.CHANGES_REQUESTED,
                        new TicketDraftRequest("Fixed", "D", null, null, "R", "St", null, null),
                        "Fixed",
                        "D",
                        null,
                        steps));
    }

    @ParameterizedTest
    @MethodSource("savedDrafts")
    void savesTheWritersVersionKeepingTheTitleWhenNoneIsGiven_AC_013_5(
            TicketStatus status,
            TicketDraftRequest request,
            String title,
            String description,
            LocalDate resolved,
            Ticket.Solution solution) {
        Ticket draft = ticket(2, status, TicketSource.UPDATE, new UUID(13, 1));
        ReflectionTestUtils.setField(draft, "writerId", CALLER);
        lock(draft);

        service.save(CALLER, draft.getId(), request);

        assertThat(draft.getTitle()).isEqualTo(title);
        assertThat(draft.getDescription()).isEqualTo(description);
        assertThat(draft.getResolvedDate()).isEqualTo(resolved);
        assertThat(draft.getSolution()).isEqualTo(solution);
        verify(audit)
                .record(
                        AuditAction.SOLUTION_VERSION_CHANGE,
                        "TICKET",
                        draft.getId(),
                        Map.of(
                                "step",
                                "SAVE",
                                "ticketId",
                                draft.getId().toString(),
                                "replacesTicketId",
                                draft.getReplacesTicketId().toString()));
    }

    @Test
    void refusesToSaveAChangesRequestedVersionWithOverlongOrMissingFields_AC_013_5() {
        Ticket draft = ticket(2, TicketStatus.CHANGES_REQUESTED, TicketSource.UPDATE, new UUID(13, 1));
        ReflectionTestUtils.setField(draft, "writerId", CALLER);
        lock(draft);

        InvalidFieldsException missing = catchThrowableOfType(
                () -> service.save(
                        CALLER,
                        draft.getId(),
                        new TicketDraftRequest("t".repeat(201), "d".repeat(10_001), null, null, " ", null, null, null)),
                InvalidFieldsException.class);

        assertThat(missing.getErrors())
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(
                        tuple("title", "MSG02"),
                        tuple("description", "MSG02"),
                        tuple("rootCause", "MSG01"),
                        tuple("resolutionSteps", "MSG01"));
        assertThat(draft.getTitle()).isEqualTo("Title");
        verifyNoInteractions(audit);
    }

    static Stream<Arguments> unsavableTickets() {
        UUID oldId = new UUID(13, 1);
        return Stream.of(
                Arguments.of(OTHER, TicketStatus.DRAFT, TicketSource.UPDATE, oldId, AccessDeniedException.class, null),
                Arguments.of(
                        CALLER,
                        TicketStatus.PUBLISHED,
                        TicketSource.UPDATE,
                        oldId,
                        BusinessRuleException.class,
                        "MSG06"),
                Arguments.of(
                        CALLER, TicketStatus.DRAFT, TicketSource.UPDATE, null, BusinessRuleException.class, "MSG06"),
                Arguments.of(
                        CALLER,
                        TicketStatus.DRAFT,
                        TicketSource.SOLUTION_FORM,
                        oldId,
                        BusinessRuleException.class,
                        "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("unsavableTickets")
    void refusesASaveByANonWriterOrOfAnUneditableTicket_AC_013_10_AC_013_11(
            UUID writerId,
            TicketStatus status,
            TicketSource source,
            UUID replaces,
            Class<? extends RuntimeException> type,
            String code) {
        Ticket draft = ticket(2, status, source, replaces);
        ReflectionTestUtils.setField(draft, "writerId", writerId);
        lock(draft);
        TicketDraftRequest request = new TicketDraftRequest("T", "D", null, null, "R", "S", null, null);

        assertThatThrownBy(() -> service.save(CALLER, draft.getId(), request))
                .isInstanceOf(type)
                .extracting(e -> e instanceof CodedException coded ? coded.getCode() : null)
                .isEqualTo(code);
        assertThat(draft.getTitle()).isEqualTo("Title");
        verifyNoInteractions(audit);
    }

    @Test
    void submitValidatesMovesToPendingReviewClearsFeedbackAndSetsDueDate_AC_013_6() {
        UUID oldId = new UUID(13, 1);
        Ticket draft = ticket(2, TicketStatus.CHANGES_REQUESTED, TicketSource.UPDATE, oldId);
        ReflectionTestUtils.setField(draft, "writerId", CALLER);
        ReflectionTestUtils.setField(draft, "changeRequestComment", "Old comment");
        lock(draft);

        service.submit(CALLER, draft.getId());

        assertThat(draft.getStatus()).isEqualTo(TicketStatus.PENDING_REVIEW);
        assertThat(draft.getChangeRequestComment()).isNull();
        verify(tickets).setReviewDueDate(draft.getId(), VIETNAM_TODAY, "1,2,3,4,5");
        verify(audit)
                .record(
                        AuditAction.SOLUTION_VERSION_CHANGE,
                        "TICKET",
                        draft.getId(),
                        Map.of(
                                "step",
                                "SUBMIT",
                                "ticketId",
                                draft.getId().toString(),
                                "replacesTicketId",
                                oldId.toString()));
    }

    static Stream<Arguments> unsubmittableSections() {
        List<Tuple> tooLong = List.of(tuple("solution", "MSG02"));
        return Stream.of(
                Arguments.of(null, "", null, List.of(tuple("rootCause", "MSG01"), tuple("resolutionSteps", "MSG01"))),
                Arguments.of(null, "a".repeat(5_001), "b".repeat(5_000), tooLong),
                // 10,001 characters only with the symptoms counted
                Arguments.of("s", "a".repeat(5_000), "b".repeat(5_000), tooLong));
    }

    @ParameterizedTest
    @MethodSource("unsubmittableSections")
    void refusesToSubmitMissingSectionsOrAnOverlongSolution_AC_013_6(
            String symptoms, String rootCause, String steps, List<Tuple> errors) {
        Ticket draft = ticket(2, TicketStatus.DRAFT, TicketSource.UPDATE, new UUID(13, 1));
        ReflectionTestUtils.setField(draft, "writerId", CALLER);
        ReflectionTestUtils.setField(draft, "symptoms", symptoms);
        ReflectionTestUtils.setField(draft, "rootCause", rootCause);
        ReflectionTestUtils.setField(draft, "resolutionSteps", steps);
        lock(draft);

        InvalidFieldsException refused =
                catchThrowableOfType(() -> service.submit(CALLER, draft.getId()), InvalidFieldsException.class);

        assertThat(refused.getErrors())
                .extracting(FieldError::field, FieldError::code)
                .containsExactlyElementsOf(errors);
        assertThat(draft.getStatus()).isEqualTo(TicketStatus.DRAFT);
        verify(tickets, never()).setReviewDueDate(any(), any(), any());
        verifyNoInteractions(events, audit);
    }

    static Stream<Arguments> submitsOfAnotherWriterOrAnUneditableVersion() {
        // Both rows could move to Pending review, so only the writer and version checks refuse them.
        return Stream.of(
                Arguments.of(OTHER, TicketStatus.DRAFT, TicketSource.UPDATE, AccessDeniedException.class, null),
                Arguments.of(CALLER, TicketStatus.EXPIRED, TicketSource.UPDATE, BusinessRuleException.class, "MSG06"),
                Arguments.of(
                        CALLER, TicketStatus.DRAFT, TicketSource.SOLUTION_FORM, BusinessRuleException.class, "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("submitsOfAnotherWriterOrAnUneditableVersion")
    void refusesASubmitByANonWriterOrOfAnUneditableTicket_AC_013_10_AC_013_11(
            UUID writerId,
            TicketStatus status,
            TicketSource source,
            Class<? extends RuntimeException> type,
            String code) {
        Ticket draft = ticket(2, status, source, new UUID(13, 1));
        ReflectionTestUtils.setField(draft, "writerId", writerId);
        lock(draft);

        assertThatThrownBy(() -> service.submit(CALLER, draft.getId()))
                .isInstanceOf(type)
                .extracting(e -> e instanceof CodedException coded ? coded.getCode() : null)
                .isEqualTo(code);
        assertThat(draft.getStatus()).isEqualTo(status);
        verify(tickets, never()).setReviewDueDate(any(), any(), any());
        verifyNoInteractions(events, audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void abandonDeletesDraftRestoresOldTicketAndAudits_AC_013_7(boolean asManager) {
        Ticket old = ticket(1, TicketStatus.UNPUBLISHED, TicketSource.MANUAL, null);
        Ticket draft = ticket(2, TicketStatus.DRAFT, TicketSource.UPDATE, old.getId());
        ReflectionTestUtils.setField(draft, "writerId", asManager ? OTHER : CALLER);
        lock(old, draft);
        when(tickets.findPlacement(PROJECT)).thenReturn(Optional.of(placement()));
        when(tickets.isProjectManager(PROJECT, CALLER)).thenReturn(true);

        service.abandon(CALLER, asManager, draft.getId());

        verify(tickets).delete(draft);
        verify(tickets).flush();
        assertThat(old.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        verify(events).publishEvent(new TicketsNeedUpdateEvent(List.of(old.getId()), NOW));
        verify(audit)
                .record(
                        AuditAction.SOLUTION_VERSION_CHANGE,
                        "TICKET",
                        draft.getId(),
                        Map.of(
                                "step",
                                "ABANDON",
                                "ticketId",
                                draft.getId().toString(),
                                "replacesTicketId",
                                old.getId().toString()));
    }

    static Stream<Arguments> unabandonableTickets() {
        UUID oldId = new UUID(13, 50);
        return Stream.of(
                Arguments.of(OTHER, TicketStatus.DRAFT, oldId, AccessDeniedException.class, null),
                Arguments.of(CALLER, TicketStatus.PENDING_REVIEW, oldId, BusinessRuleException.class, "MSG06"),
                Arguments.of(CALLER, TicketStatus.DRAFT, null, BusinessRuleException.class, "MSG06"));
    }

    @ParameterizedTest
    @MethodSource("unabandonableTickets")
    void refusesToAbandonAnotherWritersASubmittedOrAReplacingNothingVersion_AC_013_7(
            UUID writerId, TicketStatus status, UUID replaces, Class<? extends RuntimeException> type, String code) {
        Ticket draft = ticket(2, status, TicketSource.UPDATE, replaces);
        ReflectionTestUtils.setField(draft, "writerId", writerId);
        lock(draft);

        assertThatThrownBy(() -> service.abandon(CALLER, false, draft.getId()))
                .isInstanceOf(type)
                .extracting(e -> e instanceof CodedException coded ? coded.getCode() : null)
                .isEqualTo(code);
        verify(tickets, never()).delete(any());
        verifyNoInteractions(events, audit);
    }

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
        // not of source Update, although it names a Ticket it replaces
        Ticket solutionForm = ticket(3, TicketStatus.REJECTED, TicketSource.SOLUTION_FORM, new UUID(13, 1));
        Ticket orphanUpdate = ticket(6, TicketStatus.REJECTED, TicketSource.UPDATE, null);
        lock(solutionForm, orphanUpdate);

        service.onVersionRejected(List.of(solutionForm.getId(), orphanUpdate.getId()));

        verify(tickets).lockForReview(anyCollection());
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @NullSource
    @MethodSource("emptyIds")
    void keepsTheReplacedTicketUnpublishedAndNeverReturnsItToNeedsUpdateOnPublish_AC_013_9(Collection<UUID> ids) {
        // A Published new version needs no hook: the service moves a replaced Ticket only on Reject.
        Ticket old = ticket(4, TicketStatus.UNPUBLISHED, TicketSource.MANUAL, null);
        Ticket published = ticket(5, TicketStatus.PUBLISHED, TicketSource.UPDATE, old.getId());

        service.onVersionRejected(ids);

        assertThat(old.getStatus()).isEqualTo(TicketStatus.UNPUBLISHED);
        assertThat(published.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        verifyNoInteractions(tickets, events);
    }

    static Stream<Collection<UUID>> emptyIds() {
        return Stream.of(List.of());
    }

    private void lock(Ticket... stored) {
        when(tickets.lockForReview(anyCollection())).thenAnswer(call -> {
            Collection<?> ids = call.getArgument(0);
            return java.util.Arrays.stream(stored)
                    .filter(ticket -> ids.contains(ticket.getId()))
                    .toList();
        });
    }

    private static Placement placement() {
        return new SpelAwareProxyProjectionFactory()
                .createProjection(
                        Placement.class,
                        Map.of(
                                "departmentActive",
                                true,
                                "projectPublicId",
                                PROJECT,
                                "projectKey",
                                "KAN",
                                "departmentId",
                                new UUID(13, 2),
                                "departmentName",
                                "IT"));
    }

    private static Ticket ticket(long n, TicketStatus status, TicketSource source, UUID replaces) {
        Ticket ticket = Ticket.imported(
                "KAN-" + n,
                PROJECT,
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
