package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.exception.KnowledgeGapClosedException;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.mapper.KnowledgeGapMapper;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

class KnowledgeGapAssignTest {

    // 2026-12-09T17:30:00Z is 2026-12-10T00:30:00+07:00 in Asia/Ho_Chi_Minh (next calendar day in Vietnam).
    private static final Instant NOW_VIETNAM_AFTER_MIDNIGHT = Instant.parse("2026-12-09T17:30:00Z");
    private static final LocalDate TODAY_VIETNAM = LocalDate.of(2026, 12, 10);
    private static final LocalDate YESTERDAY_VIETNAM = LocalDate.of(2026, 12, 9);
    private static final LocalDate NEXT_WEEK = LocalDate.of(2026, 12, 17);

    private static final UUID CALLER_ID = UUID.fromString("12000000-0000-0000-0000-000000000001");
    private static final UUID TOPIC_ID = UUID.fromString("12000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_A = UUID.fromString("12000000-0000-0000-0000-000000000020");
    private static final UUID DEPT_B = UUID.fromString("12000000-0000-0000-0000-000000000021");
    private static final UUID ASSIGNEE_1 = UUID.fromString("12000000-0000-0000-0000-000000000030");
    private static final UUID ASSIGNEE_2 = UUID.fromString("12000000-0000-0000-0000-000000000031");
    private static final UUID INELIGIBLE_ID = UUID.fromString("12000000-0000-0000-0000-000000000032");

    private KnowledgeGapTopicRepository topics;
    private KnowledgeGapSignalRepository signals;
    private ProjectMembershipLookup membershipLookup;
    private KnowledgeGapAssignees assigneesPort;
    private GapWorkspaceZone workspaceZonePort;
    private GapDepartmentNames departmentNamesPort;
    private AccountDirectory accountDirectory;
    private UserListService userListService;
    private KnowledgeGapQueryService queryService;
    private ApplicationEventPublisher events;
    private GapScopeResolver scopeResolver;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        signals = mock(KnowledgeGapSignalRepository.class);
        membershipLookup = mock(ProjectMembershipLookup.class);
        assigneesPort = mock(KnowledgeGapAssignees.class);
        workspaceZonePort = null;
        departmentNamesPort = mock(GapDepartmentNames.class);
        accountDirectory = mock(AccountDirectory.class);
        userListService = mock(UserListService.class);
        queryService = mock(KnowledgeGapQueryService.class);
        events = mock(ApplicationEventPublisher.class);
        scopeResolver = new GapScopeResolver(membershipLookup);
    }

    @Test
    void assignsOpenTopicWithWriteLockAndReturnsDetail_AC_004_1() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_1)).thenReturn(true);

        KnowledgeGapDetailResponse expected = detailOf(
                TOPIC_ID,
                "VPN handshake timeout",
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                ASSIGNEE_1,
                "Alice Nguyen",
                TODAY_VIETNAM);
        when(queryService.detail(pm, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, TODAY_VIETNAM));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_1);
        assertThat(topic.getDueDate()).isEqualTo(TODAY_VIETNAM);
        assertThat(topic.getAssignedBy()).isEqualTo(CALLER_ID);
        assertThat(topic.getAssignedAt()).isEqualTo(NOW_VIETNAM_AFTER_MIDNIGHT);
        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(topics).save(topic);
        verify(queryService).detail(pm, TOPIC_ID.toString());
    }

    @Test
    void replacesEarlierAssignmentForNoDepartmentTopicByKnowledgeManager_AC_004_1() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, null, "Office badge reset", ASSIGNEE_1, TODAY_VIETNAM);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_2)).thenReturn(true);

        KnowledgeGapDetailResponse expected =
                detailOf(TOPIC_ID, "Office badge reset", null, ASSIGNEE_2, "Bob Tran", NEXT_WEEK);
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_2, NEXT_WEEK));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_2);
        assertThat(topic.getDueDate()).isEqualTo(NEXT_WEEK);
        assertThat(topic.getAssignedBy()).isEqualTo(CALLER_ID);
        assertThat(topic.getAssignedAt()).isEqualTo(NOW_VIETNAM_AFTER_MIDNIGHT);
    }

    @Test
    void publishesAssignedEventWithAssignKeyForNewAssignee_AC_004_2() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_1)).thenReturn(true);
        when(queryService.detail(pm, TOPIC_ID.toString()))
                .thenReturn(detailOf(
                        TOPIC_ID,
                        "VPN handshake timeout",
                        new GapDepartmentResponse(DEPT_A, "IT Support"),
                        ASSIGNEE_1,
                        "Alice Nguyen",
                        NEXT_WEEK));

        commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK));

        ArgumentCaptor<KnowledgeGapAssignedEvent> eventCaptor =
                ArgumentCaptor.forClass(KnowledgeGapAssignedEvent.class);
        verify(events).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .isEqualTo(new KnowledgeGapAssignedEvent(
                        TOPIC_ID,
                        ASSIGNEE_1,
                        "VPN handshake timeout",
                        "IT Support",
                        NEXT_WEEK,
                        "assign:" + NOW_VIETNAM_AFTER_MIDNIGHT));
    }

    @Test
    void publishesAssignedEventWithNullDepartmentNameWhenReassignedNoDepartmentTopic_AC_004_2() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, null, "Office badge reset", ASSIGNEE_1, TODAY_VIETNAM);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_2)).thenReturn(true);
        when(queryService.detail(km, TOPIC_ID.toString()))
                .thenReturn(detailOf(TOPIC_ID, "Office badge reset", null, ASSIGNEE_2, "Bob Tran", NEXT_WEEK));

        commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_2, NEXT_WEEK));

        ArgumentCaptor<KnowledgeGapAssignedEvent> eventCaptor =
                ArgumentCaptor.forClass(KnowledgeGapAssignedEvent.class);
        verify(events).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .isEqualTo(new KnowledgeGapAssignedEvent(
                        TOPIC_ID,
                        ASSIGNEE_2,
                        "Office badge reset",
                        null,
                        NEXT_WEEK,
                        "assign:" + NOW_VIETNAM_AFTER_MIDNIGHT));
    }

    @Test
    void storesNewDueDateWithoutPublishingEventWhenAssigneeUnchanged_AC_004_3() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", ASSIGNEE_1, TODAY_VIETNAM);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_1)).thenReturn(true);
        when(queryService.detail(pm, TOPIC_ID.toString()))
                .thenReturn(detailOf(
                        TOPIC_ID,
                        "VPN handshake timeout",
                        new GapDepartmentResponse(DEPT_A, "IT Support"),
                        ASSIGNEE_1,
                        "Alice Nguyen",
                        NEXT_WEEK));

        commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK));

        assertThat(topic.getAssigneeId()).isEqualTo(ASSIGNEE_1);
        assertThat(topic.getDueDate()).isEqualTo(NEXT_WEEK);
        assertThat(topic.getAssignedBy()).isEqualTo(CALLER_ID);
        assertThat(topic.getAssignedAt()).isEqualTo(NOW_VIETNAM_AFTER_MIDNIGHT);
        verify(topics).save(topic);
        verifyNoInteractions(events);
    }

    @Test
    void doubleSubmitOfSameAssignmentPublishesEventOnlyOnce_Edge21_AC_004_3() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(ASSIGNEE_1)).thenReturn(true);
        when(queryService.detail(pm, TOPIC_ID.toString()))
                .thenReturn(detailOf(
                        TOPIC_ID,
                        "VPN handshake timeout",
                        new GapDepartmentResponse(DEPT_A, "IT Support"),
                        ASSIGNEE_1,
                        "Alice Nguyen",
                        NEXT_WEEK));

        KnowledgeGapCommandServiceImpl svc = commandService(NOW_VIETNAM_AFTER_MIDNIGHT);
        AssignKnowledgeGapRequest request = new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK);

        svc.assign(pm, TOPIC_ID.toString(), request);
        svc.assign(pm, TOPIC_ID.toString(), request);

        verify(topics, times(2)).save(topic);
        verify(events, times(1)).publishEvent(any(KnowledgeGapAssignedEvent.class));
    }

    @Test
    void searchesAssigneesThroughPortWithTrimmedQueryAndLimit20_AC_004_4() {
        List<AssigneeOption> matching = List.of(
                new AssigneeOption(ASSIGNEE_1, "Alice Nguyen", "alice@example.test"),
                new AssigneeOption(ASSIGNEE_2, null, "bob@example.test"));
        when(assigneesPort.search("alice", 20)).thenReturn(matching);

        KnowledgeGapQueryServiceImpl realQuery = realQueryService(NOW_VIETNAM_AFTER_MIDNIGHT);
        assertThat(realQuery.assignees("  alice  ")).containsExactlyElementsOf(matching);
        verify(assigneesPort).search("alice", 20);

        when(assigneesPort.search("", 20)).thenReturn(List.of());
        assertThat(realQuery.assignees(null)).isEmpty();
        verify(assigneesPort).search("", 20);

        List<AssigneeOption> overflow = IntStream.range(0, 25)
                .mapToObj(i -> new AssigneeOption(UUID.randomUUID(), "User " + i, "u" + i + "@example.test"))
                .toList();
        when(assigneesPort.search("u", 20)).thenReturn(overflow);
        assertThat(realQuery.assignees("u")).hasSize(20);

        assigneesPort = null;
        assertThat(realQueryService(NOW_VIETNAM_AFTER_MIDNIGHT).assignees("alice"))
                .isEmpty();
    }

    @Test
    void rejectsMissingAssigneeIdOrDueDateWith400Msg01BeforeLoadingTopic_AC_004_5() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        KnowledgeGapCommandServiceImpl svc = commandService(NOW_VIETNAM_AFTER_MIDNIGHT);

        assertThatThrownBy(() -> svc.assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(null, NEXT_WEEK)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG01");
                    assertThat(coded.getField()).isEqualTo("assigneeId");
                    assertThat(coded.getParams()).containsEntry("field_name", "assigneeId");
                });

        assertThatThrownBy(() -> svc.assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, null)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG01");
                    assertThat(coded.getField()).isEqualTo("dueDate");
                    assertThat(coded.getParams()).containsEntry("field_name", "dueDate");
                });

        assertThatThrownBy(() -> svc.assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(null, null)))
                .isInstanceOf(InvalidFieldsException.class)
                .satisfies(error -> {
                    InvalidFieldsException invalid = (InvalidFieldsException) error;
                    assertThat(invalid.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(invalid.getCode()).isEqualTo("MSG01");
                    assertThat(invalid.getErrors()).hasSize(2);
                });

        verifyNoInteractions(topics, membershipLookup, assigneesPort, queryService, events);
    }

    @Test
    void rejectsPastDueDateInWorkspaceTimeZoneWith400MsgNewKg1_AC_004_5() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));

        // Default Asia/Ho_Chi_Minh: at 2026-12-09T17:30:00Z, local date is 2026-12-10 so 2026-12-09 is in the past.
        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, YESTERDAY_VIETNAM)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG_NEW_KG_1");
                    assertThat(coded.getField()).isEqualTo("dueDate");
                });

        assertThat(topic.getAssigneeId()).isNull();
        assertThat(topic.getDueDate()).isNull();
        verify(topics, never()).save(any());
        verifyNoInteractions(assigneesPort, queryService, events);

        // In UTC, local date is still 2026-12-09, so 2026-12-09 is today and accepted.
        workspaceZonePort = () -> ZoneId.of("UTC");
        when(assigneesPort.isEligible(ASSIGNEE_1)).thenReturn(true);
        KnowledgeGapDetailResponse expected = detailOf(
                TOPIC_ID,
                "VPN handshake timeout",
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                ASSIGNEE_1,
                "Alice Nguyen",
                YESTERDAY_VIETNAM);
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expected);

        assertThat(commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, YESTERDAY_VIETNAM)))
                .isEqualTo(expected);
        assertThat(topic.getDueDate()).isEqualTo(YESTERDAY_VIETNAM);
    }

    @Test
    void rejectsIneligibleDeactivatedOrWrongRoleAssigneeWith400Msg06_Edge20_AC_004_6() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(assigneesPort.isEligible(INELIGIBLE_ID)).thenReturn(false);

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(INELIGIBLE_ID, NEXT_WEEK)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG06");
                    assertThat(coded.getField()).isNull();
                });

        assertThat(topic.getAssigneeId()).isNull();
        assertThat(topic.getDueDate()).isNull();
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void rejectsEveryAssigneeWith400Msg06WhenAssigneesPortHasNoBean_Edge20_AC_004_6() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        assigneesPort = null;

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(km, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG06");
                });

        assertThat(topic.getAssigneeId()).isNull();
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void rejectsClosedTopicWith409MsgNewKg2BeforeDueDateAndAssigneeChecks_AC_004_7() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic closed = closedTopic(TOPIC_ID, DEPT_A, "Resolved VPN issue");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(closed));

        // Past due date and ineligible assignee: 409 MSG_NEW_KG_2 must still win per the command error order.
        AssignKnowledgeGapRequest invalidRequest = new AssignKnowledgeGapRequest(INELIGIBLE_ID, YESTERDAY_VIETNAM);
        assertThatThrownBy(() ->
                        commandService(NOW_VIETNAM_AFTER_MIDNIGHT).assign(km, TOPIC_ID.toString(), invalidRequest))
                .isInstanceOf(KnowledgeGapClosedException.class)
                .satisfies(error -> {
                    KnowledgeGapClosedException coded = (KnowledgeGapClosedException) error;
                    assertThat(coded.getCode()).isEqualTo("MSG_NEW_KG_2");
                    assertThat(coded.getParams()).isEmpty();
                });

        assertThat(closed.getAssigneeId()).isNull();
        verify(topics, never()).save(any());
        verifyNoInteractions(assigneesPort, queryService, events);
    }

    @Test
    void rejectsProjectManagerSeeingTopicOnlyAsAssigneeWith403Msg08_Edge19_AC_004_8() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        // PM manages DEPT_A only, but sees this closed DEPT_B topic because it is assigned to them.
        // 403 MSG08 must fire before 409 MSG_NEW_KG_2 and store nothing.
        KnowledgeGapTopic deptBTopic = closedTopic(TOPIC_ID, DEPT_B, "Other department gap");
        ReflectionTestUtils.setField(deptBTopic, "assigneeId", CALLER_ID);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(deptBTopic));

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_2, NEXT_WEEK)))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(deptBTopic.getAssigneeId()).isEqualTo(CALLER_ID);
        verify(topics, never()).save(any());
        verifyNoInteractions(assigneesPort, queryService, events);
    }

    @Test
    void rejectsTicketResolverAssignedToTopicWith403Msg08_AC_004_8() {
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic assigned = openTopic(TOPIC_ID, DEPT_A, "Assigned to resolver", CALLER_ID, TODAY_VIETNAM);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(assigned));

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(resolver, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_2, NEXT_WEEK)))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(assigned.getAssigneeId()).isEqualTo(CALLER_ID);
        verify(topics, never()).save(any());
        verifyNoInteractions(assigneesPort, queryService, events);
    }

    @Test
    void rejectsOutOfScopeAndUnknownTopicWith404Msg04BeforeManagerAndClosedChecks_AC_004_8() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        // Out-of-scope DEPT_B topic (not assigned to PM) -> 404 MSG04 (not 403/409).
        KnowledgeGapTopic hidden = closedTopic(TOPIC_ID, DEPT_B, "Hidden topic");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(hidden));

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK)))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        // Unknown topic id -> 404 MSG04.
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(pm, TOPIC_ID.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK)))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        verify(topics, never()).save(any());
        verifyNoInteractions(assigneesPort, queryService, events);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1-1-1-1-1", "", "   "})
    void rejectsNonUuidGapIdWith404Msg04WithoutQueryingRepositories_AC_004_8(String rawId) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);

        assertThatThrownBy(() -> commandService(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .assign(km, rawId, new AssignKnowledgeGapRequest(ASSIGNEE_1, NEXT_WEEK)))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        verifyNoInteractions(topics, membershipLookup, assigneesPort, queryService, events);
    }

    private KnowledgeGapCommandServiceImpl commandService(Instant now) {
        return new KnowledgeGapCommandServiceImpl(
                topics,
                scopeResolver,
                ports(),
                queryService,
                events,
                provider(Clock.class, Clock.fixed(now, ZoneOffset.UTC)));
    }

    private KnowledgeGapQueryServiceImpl realQueryService(Instant now) {
        return new KnowledgeGapQueryServiceImpl(
                topics,
                signals,
                scopeResolver,
                ports(),
                accountDirectory,
                userListService,
                Mappers.getMapper(KnowledgeGapMapper.class),
                provider(Clock.class, Clock.fixed(now, ZoneOffset.UTC)));
    }

    private GapPorts ports() {
        return new GapPorts(
                provider(KnowledgeGapAssignees.class, assigneesPort),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, workspaceZonePort),
                provider(GapDepartmentNames.class, departmentNamesPort),
                userListService);
    }

    private static TSolveUser user(Role... roles) {
        return new TSolveUser(CALLER_ID, "caller@example.test", "Caller", Set.of(roles));
    }

    private static KnowledgeGapTopic openTopic(
            UUID id, UUID departmentId, String title, UUID assigneeId, LocalDate dueDate) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        ReflectionTestUtils.setField(topic, "signalCount", 3);
        ReflectionTestUtils.setField(topic, "lastSignalAt", NOW_VIETNAM_AFTER_MIDNIGHT);
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "createdAt", NOW_VIETNAM_AFTER_MIDNIGHT);
        return topic;
    }

    private static KnowledgeGapTopic closedTopic(UUID id, UUID departmentId, String title) {
        KnowledgeGapTopic topic = openTopic(id, departmentId, title, null, null);
        ReflectionTestUtils.setField(topic, "status", GapStatus.CLOSED);
        ReflectionTestUtils.setField(topic, "closedAt", NOW_VIETNAM_AFTER_MIDNIGHT);
        return topic;
    }

    private static KnowledgeGapDetailResponse detailOf(
            UUID id,
            String title,
            GapDepartmentResponse department,
            UUID assigneeId,
            String assigneeName,
            LocalDate dueDate) {
        return new KnowledgeGapDetailResponse(
                id,
                title,
                department,
                GapStatus.OPEN,
                false,
                3,
                3,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                new GapPersonResponse(assigneeId, assigneeName),
                dueDate,
                false,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                List.of(),
                null,
                null,
                null,
                null,
                null);
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
