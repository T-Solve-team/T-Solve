package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.TicketsPublishedEvent;
import vn.tsolve.ticket.event.UpdateAssignedEvent;
import vn.tsolve.ticket.exception.InvalidUpdateAssigneeException;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketDecisionService;
import vn.tsolve.ticket.service.TicketDecisionService.Action;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.UpdateSolutionService;

class TicketDecisionServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-11-14T18:00:00Z");
    private static final UUID REVIEWER = new UUID(10, 1);
    private static final UUID ASSIGNEE = new UUID(10, 2);
    private static final UUID PROJECT = new UUID(10, 3);
    private static final UUID OTHER_PROJECT = new UUID(10, 4);

    private final TicketRepository tickets = mock(TicketRepository.class);
    private final TicketDecisionRepository decisions = mock(TicketDecisionRepository.class);
    private final SolutionNotifier notifier = mock(SolutionNotifier.class);
    private final AuditService audit = mock(AuditService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final UpdateSolutionService updateSolutions = mock(UpdateSolutionService.class);
    private final TicketOpenAccess openAccess = mock(TicketOpenAccess.class);
    private final List<Ticket> store = new ArrayList<>();

    // NOW is Saturday 18:00 UTC, already Sunday in the Workspace's zone, whose weekend is Friday and Saturday.
    private final ReviewCalendar calendar = new ReviewCalendar(new FixedWorkingHours(new WorkingHoursSettings(
            LocalTime.of(8, 0),
            LocalTime.of(17, 0),
            EnumSet.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY),
            ZoneId.of("Asia/Ho_Chi_Minh"))));

    private TicketDecisionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TicketDecisionServiceImpl(
                tickets,
                decisions,
                Clock.fixed(NOW, ZoneOffset.UTC),
                calendar,
                notifier,
                audit,
                new TicketTransitions(events),
                updateSolutions,
                Optional.of(openAccess),
                events);
        when(decisions.saveAll(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void interfaceDefaultDecideDelegatesWithWholeCompanyFalse() {
        List<Object> captured = new ArrayList<>();
        TicketDecisionService stub = new TicketDecisionService() {
            @Override
            public int sendBack(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
                return 0;
            }

            @Override
            public int unpublish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
                return 0;
            }

            @Override
            public int republish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
                return 0;
            }

            @Override
            public int decide(
                    UUID reviewerId,
                    Set<UUID> managedProjectIds,
                    List<UUID> ticketIds,
                    Action action,
                    String feedback,
                    boolean wholeCompany) {
                captured.addAll(List.of(reviewerId, managedProjectIds, ticketIds, action, wholeCompany));
                return 3;
            }

            @Override
            public void assignUpdate(UUID reviewerId, Set<UUID> managedProjectIds, UUID ticketId, UUID assigneeId) {}

            @Override
            public int stillRight(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, String reason) {
                return 0;
            }
        };
        UUID id = new UUID(1, 1);

        assertThat(stub.decide(REVIEWER, Set.of(PROJECT), List.of(id), Action.APPROVED, null))
                .isEqualTo(3);
        assertThat(captured).containsExactly(REVIEWER, Set.of(PROJECT), List.of(id), Action.APPROVED, false);
    }

    @Test
    void decideFiveArgApprovesWithoutWideningScope() {
        Ticket ticket = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);

        int count = service.decide(REVIEWER, Set.of(PROJECT), List.of(ticket.getId()), Action.APPROVED, "ignored");

        assertThat(count).isEqualTo(1);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.PUBLISHED);
        assertThat(ticket.getSolutionScope()).isEqualTo(SolutionScope.DEPARTMENT);
        assertThat(ticket.getRejectionReason()).isNull();
        assertThat(ticket.getChangeRequestComment()).isNull();
        assertThat(savedDecisions())
                .extracting("ticketId", "reviewerId", "decision", "feedback", "decidedAt")
                .containsExactly(tuple(ticket.getId(), REVIEWER, TicketDecision.Decision.APPROVED, null, NOW));
        verify(audit).record(AuditAction.APPROVE, "TICKET", ticket.getId());
        verify(events).publishEvent(new TicketsPublishedEvent(List.of(ticket.getId())));
        verify(notifier).decided(eqList(ticket), any(), org.mockito.ArgumentMatchers.eq(Action.APPROVED));
        verifyNoInteractions(updateSolutions);
    }

    @Test
    void decideApproveWithWholeCompanyWidensOnlyDepartmentScope() {
        Ticket department =
                stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);
        Ticket project = stored(2, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.PROJECT);
        Ticket company = stored(3, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.COMPANY);

        int count = service.decide(
                REVIEWER,
                Set.of(PROJECT),
                List.of(department.getId(), project.getId(), company.getId()),
                Action.APPROVED,
                null,
                true);

        assertThat(count).isEqualTo(3);
        assertThat(department.getSolutionScope()).isEqualTo(SolutionScope.COMPANY);
        assertThat(project.getSolutionScope()).isEqualTo(SolutionScope.PROJECT);
        assertThat(company.getSolutionScope()).isEqualTo(SolutionScope.COMPANY);
    }

    @Test
    void decideRejectCallsUpdateHookOnlyForUpdateVersions() {
        Ticket form = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);
        Ticket update = stored(2, TicketSource.UPDATE, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);

        int count = service.decide(
                REVIEWER, Set.of(PROJECT), List.of(form.getId(), update.getId()), Action.REJECTED, "  Wrong fix  ");

        assertThat(count).isEqualTo(2);
        assertThat(List.of(form, update))
                .extracting(Ticket::getStatus, Ticket::getRejectionReason, Ticket::getChangeRequestComment)
                .containsOnly(tuple(TicketStatus.REJECTED, "Wrong fix", null));
        verify(updateSolutions).onVersionRejected(List.of(update.getId()));
        verify(audit).record(AuditAction.REJECT, "TICKET", form.getId());
        verify(audit).record(AuditAction.REJECT, "TICKET", update.getId());
        verify(notifier).decided(any(), any(), org.mockito.ArgumentMatchers.eq(Action.REJECTED));
    }

    @Test
    void decideRejectSkipsUpdateHookWhenNoUpdateVersionInBatch() {
        Ticket form = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);

        service.decide(REVIEWER, Set.of(PROJECT), List.of(form.getId()), Action.REJECTED, "Not reproducible");

        verifyNoInteractions(updateSolutions);
    }

    @Test
    void decideRequestChangesStoresTrimmedCommentAndAudits() {
        Ticket form = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);

        int count = service.decide(
                REVIEWER, Set.of(PROJECT), List.of(form.getId()), Action.CHANGES_REQUESTED, "  Add root cause  ");

        assertThat(count).isEqualTo(1);
        assertThat(form.getStatus()).isEqualTo(TicketStatus.CHANGES_REQUESTED);
        assertThat(form.getChangeRequestComment()).isEqualTo("Add root cause");
        assertThat(form.getRejectionReason()).isNull();
        verify(audit).record(AuditAction.REQUEST_CHANGES, "TICKET", form.getId());
        verify(notifier).decided(any(), any(), org.mockito.ArgumentMatchers.eq(Action.CHANGES_REQUESTED));
        verifyNoInteractions(updateSolutions, events);
    }

    @ParameterizedTest
    @MethodSource("invalidDecisions")
    void decideRejectsBadFeedbackOrANullTicketIdWith400(List<UUID> ids, Action action, String feedback) {
        assertThatThrownBy(() -> service.decide(REVIEWER, Set.of(PROJECT), ids, action, feedback))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode.value")
                .isEqualTo(400);
        verifyNoInteractions(tickets, decisions, audit, notifier, events, updateSolutions);
    }

    static Stream<Arguments> invalidDecisions() {
        List<UUID> one = List.of(new UUID(1, 1));
        String tooLong = "x".repeat(1001);
        return Stream.of(
                Arguments.of(one, Action.REJECTED, null),
                Arguments.of(one, Action.REJECTED, "   "),
                Arguments.of(one, Action.REJECTED, tooLong),
                Arguments.of(one, Action.CHANGES_REQUESTED, null),
                Arguments.of(one, Action.CHANGES_REQUESTED, " "),
                Arguments.of(one, Action.CHANGES_REQUESTED, tooLong),
                Arguments.of(Arrays.asList(new UUID(1, 1), null), Action.APPROVED, null));
    }

    static Stream<Arguments> unverifiedCalls() {
        return Stream.of(
                Arguments.of(null, Set.of(PROJECT), Action.APPROVED, NullPointerException.class),
                Arguments.of(REVIEWER, Set.of(PROJECT), null, NullPointerException.class),
                Arguments.of(REVIEWER, Set.of(), Action.APPROVED, ProjectAccessDeniedException.class));
    }

    @ParameterizedTest
    @MethodSource("unverifiedCalls")
    void decideRejectsNullReviewerNullActionAndEmptyManagedProjects(
            UUID reviewer, Set<UUID> managed, Action action, Class<? extends Throwable> type) {
        assertThatThrownBy(() -> service.decide(reviewer, managed, List.of(new UUID(1, 1)), action, null))
                .isInstanceOf(type);
        verifyNoInteractions(tickets, decisions, audit, notifier, events);
    }

    @ParameterizedTest
    @CsvSource({
        "CSV, PENDING_REVIEW, CHANGES_REQUESTED, vn.tsolve.ticket.exception.ReviewSourceNotEligibleException, MSG18",
        "CSV, PENDING_REVIEW, APPROVED, vn.tsolve.common.exception.BusinessRuleException, MSG06",
        "SOLUTION_FORM, PUBLISHED, APPROVED, vn.tsolve.common.exception.BusinessRuleException, MSG06"
    })
    void decideRejectsImportedSourceAndWrongStatusInMultiItemBatch(
            TicketSource source, TicketStatus status, Action action, Class<? extends Throwable> type, String code) {
        Ticket valid = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.PENDING_REVIEW, SolutionScope.DEPARTMENT);
        Ticket second = stored(2, source, status, SolutionScope.DEPARTMENT);

        assertThatThrownBy(() -> service.decide(
                        REVIEWER, Set.of(PROJECT), List.of(valid.getId(), second.getId()), action, "fix"))
                .isInstanceOf(type)
                .extracting("code")
                .isEqualTo(code);

        assertThat(valid.getStatus()).isEqualTo(TicketStatus.PENDING_REVIEW);
        verifyNoInteractions(decisions, audit, notifier, events, updateSolutions);
    }

    @Test
    void sendBackResetsExpiredReviewedTicketsAndNotifiesManagers() {
        Ticket a = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.EXPIRED, SolutionScope.DEPARTMENT);
        Ticket b = stored(2, TicketSource.UPDATE, TicketStatus.EXPIRED, SolutionScope.DEPARTMENT);
        // the review period counts from the Workspace's day and on its working weekdays
        when(tickets.sendBack(List.of(a.getId(), b.getId()), LocalDate.of(2026, 11, 15), "1,2,3,4,7", NOW))
                .thenReturn(2);

        int count = service.sendBack(REVIEWER, Set.of(PROJECT), List.of(a.getId(), b.getId()));

        assertThat(count).isEqualTo(2);
        assertThat(savedDecisions())
                .extracting("ticketId", "reviewerId", "decision", "feedback", "decidedAt")
                .containsExactly(
                        tuple(a.getId(), REVIEWER, TicketDecision.Decision.SEND_BACK, null, NOW),
                        tuple(b.getId(), REVIEWER, TicketDecision.Decision.SEND_BACK, null, NOW));
        verify(notifier).waitingReview(PROJECT, a.getId(), "DEC-1", "Title 1");
        verify(notifier).waitingReview(PROJECT, b.getId(), "DEC-2", "Title 2");
    }

    @ParameterizedTest
    @CsvSource({"SOLUTION_FORM, PENDING_REVIEW", "CSV, EXPIRED"})
    void sendBackRejectsABatchWhoseSecondTicketIsNotExpiredOrNotReviewed(TicketSource source, TicketStatus status) {
        Ticket expired = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.EXPIRED, SolutionScope.DEPARTMENT);
        Ticket second = stored(2, source, status, SolutionScope.DEPARTMENT);

        assertThatThrownBy(() -> service.sendBack(REVIEWER, Set.of(PROJECT), List.of(expired.getId(), second.getId())))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verifyNoInteractions(decisions, notifier);
    }

    @Test
    void sendBackThatChangesFewerTicketsThanAskedSavesNothing() {
        // the unstubbed update changes no row
        Ticket expired = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.EXPIRED, SolutionScope.DEPARTMENT);

        assertThatThrownBy(() -> service.sendBack(REVIEWER, Set.of(PROJECT), List.of(expired.getId())))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verifyNoInteractions(decisions, notifier);
    }

    @Test
    void assignUpdateAssignsEligibleAccountPublishesEventAndAudits_AC_018_2() {
        Ticket ticket = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        when(tickets.isActiveResolverOrManager(ASSIGNEE)).thenReturn(true);
        when(openAccess.mayOpen(ASSIGNEE, ticket)).thenReturn(true);

        service.assignUpdate(REVIEWER, Set.of(PROJECT), ticket.getId(), ASSIGNEE);

        assertThat(ticket.getUpdateAssigneeId()).isEqualTo(ASSIGNEE);
        assertThat(ticket.getUpdatedAt()).isEqualTo(NOW);
        verify(events).publishEvent(new UpdateAssignedEvent(ticket.getId(), ASSIGNEE, NOW));
        verify(audit).record(AuditAction.UPDATE_ASSIGNED, "TICKET", ticket.getId(), Map.of("assigneeId", ASSIGNEE));
    }

    static Stream<Arguments> missingIds() {
        return Stream.of(Arguments.of(null, ASSIGNEE), Arguments.of(new UUID(10, 1), null));
    }

    @ParameterizedTest
    @MethodSource("missingIds")
    void assignUpdateRejectsANullTicketOrAssigneeWithoutReading_AC_018_3(UUID ticketId, UUID assigneeId) {
        assertThatThrownBy(() -> service.assignUpdate(REVIEWER, Set.of(PROJECT), ticketId, assigneeId))
                .isInstanceOf(InvalidUpdateAssigneeException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        verifyNoInteractions(tickets, events, audit);
    }

    /** Ticket 1 needs an update, 2 is Published, 3 belongs to another Project, 9 does not exist. */
    @ParameterizedTest
    @CsvSource({
        "9, true, true, vn.tsolve.common.exception.NotFoundException, MSG04",
        "3, true, true, vn.tsolve.ticket.exception.ProjectAccessDeniedException, MSG08",
        "2, true, true, vn.tsolve.common.exception.BusinessRuleException, MSG06",
        "1, false, true, vn.tsolve.ticket.exception.InvalidUpdateAssigneeException, MSG06",
        "1, true, false, vn.tsolve.ticket.exception.InvalidUpdateAssigneeException, MSG06"
    })
    void assignUpdateRejectsATicketOrAssigneeThatIsNotEligible_AC_018_3(
            long ticketNo, boolean active, boolean mayOpen, Class<? extends Throwable> type, String code) {
        Ticket needsUpdate = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        stored(2, TicketSource.SOLUTION_FORM, TicketStatus.PUBLISHED, SolutionScope.DEPARTMENT);
        stored(3, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT, OTHER_PROJECT);
        when(tickets.isActiveResolverOrManager(ASSIGNEE)).thenReturn(active);
        when(openAccess.mayOpen(ASSIGNEE, needsUpdate)).thenReturn(mayOpen);

        assertThatThrownBy(() -> service.assignUpdate(REVIEWER, Set.of(PROJECT), new UUID(10, ticketNo), ASSIGNEE))
                .isInstanceOf(type)
                .extracting("code")
                .isEqualTo(code);
        verifyNoInteractions(events, audit);
    }

    @Test
    void assignUpdateDeniesEveryAssigneeWithoutTheOpenAccessRule_AC_018_3() {
        Ticket needsUpdate = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        when(tickets.isActiveResolverOrManager(ASSIGNEE)).thenReturn(true);
        TicketDecisionServiceImpl withoutOpenAccess = new TicketDecisionServiceImpl(
                tickets,
                decisions,
                Clock.fixed(NOW, ZoneOffset.UTC),
                calendar,
                notifier,
                audit,
                new TicketTransitions(events),
                updateSolutions);
        assertThatThrownBy(
                        () -> withoutOpenAccess.assignUpdate(REVIEWER, Set.of(PROJECT), needsUpdate.getId(), ASSIGNEE))
                .isInstanceOf(InvalidUpdateAssigneeException.class);
        verifyNoInteractions(events, audit);
    }

    @Test
    void stillRightPublishesNeedsUpdateTicketsAndSavesDecision() {
        Ticket a = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        Ticket b = stored(2, TicketSource.MANUAL, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        when(tickets.findIdsWithOpenVersion(List.of(a.getId(), b.getId()))).thenReturn(Set.of());

        int count = service.stillRight(REVIEWER, Set.of(PROJECT), List.of(a.getId(), b.getId()), "  Verified OK  ");

        assertThat(count).isEqualTo(2);
        assertThat(List.of(a, b)).extracting(Ticket::getStatus).containsOnly(TicketStatus.PUBLISHED);
        assertThat(savedDecisions())
                .extracting("ticketId", "reviewerId", "decision", "feedback", "decidedAt")
                .containsExactly(
                        tuple(a.getId(), REVIEWER, TicketDecision.Decision.STILL_RIGHT, "Verified OK", NOW),
                        tuple(b.getId(), REVIEWER, TicketDecision.Decision.STILL_RIGHT, "Verified OK", NOW));
        verify(events).publishEvent(new TicketsPublishedEvent(List.of(a.getId(), b.getId())));
    }

    static Stream<String> invalidReasons() {
        return Stream.of(null, "   ", "x".repeat(1001));
    }

    @ParameterizedTest
    @MethodSource("invalidReasons")
    void stillRightRejectsAMissingBlankOrOverlongReason(String reason) {
        assertThatThrownBy(() -> service.stillRight(REVIEWER, Set.of(PROJECT), List.of(new UUID(1, 1)), reason))
                .isInstanceOf(ResponseStatusException.class)
                .extracting("statusCode.value")
                .isEqualTo(400);
        verifyNoInteractions(tickets, decisions, events);
    }

    /** The second ticket is not in Needs update, or already has an open version. */
    @ParameterizedTest
    @CsvSource({"PUBLISHED, false", "NEEDS_UPDATE, true"})
    void stillRightRejectsABatchWithOneIneligibleTicket(TicketStatus status, boolean openVersion) {
        Ticket a = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.NEEDS_UPDATE, SolutionScope.DEPARTMENT);
        Ticket second = stored(2, TicketSource.SOLUTION_FORM, status, SolutionScope.DEPARTMENT);
        List<UUID> ids = List.of(a.getId(), second.getId());
        when(tickets.findIdsWithOpenVersion(ids)).thenReturn(openVersion ? Set.of(second.getId()) : Set.of());

        assertThatThrownBy(() -> service.stillRight(REVIEWER, Set.of(PROJECT), ids, "Valid"))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        assertThat(a.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        verifyNoInteractions(decisions, events);
    }

    @ParameterizedTest
    @EnumSource(
            value = TicketStatus.class,
            names = {"PUBLISHED", "NEEDS_UPDATE"})
    void unpublishAllowsPublishedAndNeedsUpdate(TicketStatus status) {
        Ticket ticket = stored(1, TicketSource.SOLUTION_FORM, status, SolutionScope.DEPARTMENT);

        assertThat(service.unpublish(REVIEWER, Set.of(PROJECT), List.of(ticket.getId())))
                .isEqualTo(1);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.UNPUBLISHED);
    }

    @Test
    void republishRefusesTicketWithNewerVersion_AC_009_2() {
        Ticket old = stored(1, TicketSource.SOLUTION_FORM, TicketStatus.UNPUBLISHED, SolutionScope.DEPARTMENT);
        when(tickets.findIdsWithNewerVersion(List.of(old.getId()))).thenReturn(Set.of(old.getId()));

        assertThatThrownBy(() -> service.republish(REVIEWER, Set.of(PROJECT), List.of(old.getId())))
                .isInstanceOf(BusinessRuleException.class)
                .extracting("code")
                .isEqualTo("MSG06");
        assertThat(old.getStatus()).isEqualTo(TicketStatus.UNPUBLISHED);
        verifyNoInteractions(decisions, audit, events);
    }

    private static List<Ticket> eqList(Ticket... items) {
        return org.mockito.ArgumentMatchers.eq(List.of(items));
    }

    @SuppressWarnings("unchecked")
    private List<TicketDecision> savedDecisions() {
        ArgumentCaptor<List<TicketDecision>> captor = ArgumentCaptor.forClass(List.class);
        verify(decisions).saveAll(captor.capture());
        return captor.getValue();
    }

    private Ticket stored(long n, TicketSource source, TicketStatus status, SolutionScope scope) {
        return stored(n, source, status, scope, PROJECT);
    }

    private Ticket stored(long n, TicketSource source, TicketStatus status, SolutionScope scope, UUID projectId) {
        Ticket ticket = Ticket.imported(
                "DEC-" + n,
                projectId,
                source,
                null,
                "Title " + n,
                null,
                "Writer",
                null,
                null,
                scope,
                new Ticket.Solution("s", "r", "steps", null, "scope"));
        ReflectionTestUtils.setField(ticket, "id", new UUID(10, n));
        ReflectionTestUtils.setField(ticket, "status", status);
        store.add(ticket);
        when(tickets.lockForReview(anyCollection())).thenAnswer(call -> {
            Collection<UUID> ids = call.getArgument(0);
            return store.stream().filter(t -> ids.contains(t.getId())).toList();
        });
        return ticket;
    }
}
