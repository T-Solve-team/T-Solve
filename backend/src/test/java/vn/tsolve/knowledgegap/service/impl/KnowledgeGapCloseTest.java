package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapClosedException;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

class KnowledgeGapCloseTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant LAST_SIGNAL_AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant ASSIGNED_AT = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant CLOSED_AT = Instant.parse("2026-12-10T04:00:00Z");
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 12, 20);

    private static final UUID CALLER_ID = UUID.fromString("13000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("13000000-0000-0000-0000-000000000002");
    private static final UUID ASSIGNER_ID = UUID.fromString("13000000-0000-0000-0000-000000000003");
    private static final UUID TOPIC_ID = UUID.fromString("13000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_A = UUID.fromString("13000000-0000-0000-0000-000000000020");
    private static final UUID DEPT_B = UUID.fromString("13000000-0000-0000-0000-000000000021");
    private static final UUID SOLUTION_ID = UUID.fromString("13000000-0000-0000-0000-000000000030");
    private static final UUID WIKI_ID = UUID.fromString("13000000-0000-0000-0000-000000000031");
    private static final UUID HIDDEN_LINK_ID = UUID.fromString("13000000-0000-0000-0000-000000000032");
    private static final UUID EXISTING_LINK_ID = UUID.fromString("13000000-0000-0000-0000-000000000033");

    private static final ProjectMembership PM_OF_DEPT_A =
            new ProjectMembership(UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER);

    private KnowledgeGapTopicRepository topics;
    private ProjectMembershipLookup membershipLookup;
    private GapSolutionLinks solutionLinksPort;
    private GapWikiLinks wikiLinksPort;
    private UserListService userListService;
    private KnowledgeGapQueryService queryService;
    private ApplicationEventPublisher events;
    private GapScopeResolver scopeResolver;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        membershipLookup = mock(ProjectMembershipLookup.class);
        solutionLinksPort = mock(GapSolutionLinks.class);
        wikiLinksPort = mock(GapWikiLinks.class);
        userListService = mock(UserListService.class);
        queryService = mock(KnowledgeGapQueryService.class);
        events = mock(ApplicationEventPublisher.class);
        scopeResolver = new GapScopeResolver(membershipLookup);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("closers")
    void closesOpenTopicWithSolutionOrWikiLinkAndKeepsAssignmentAndSignals_AC_005_1_AC_005_2(
            String label,
            Role role,
            List<ProjectMembership> memberships,
            UUID departmentId,
            UUID assigneeId,
            LocalDate dueDate,
            GapLinkType linkType,
            UUID linkId,
            String linkTitle) {
        TSolveUser caller = user(role);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(memberships);
        KnowledgeGapTopic topic = openTopic(TOPIC_ID, departmentId, "VPN handshake timeout", assigneeId, dueDate);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(solutionLinksPort.solution(CALLER_ID, SOLUTION_ID)).thenReturn(Optional.of(linkTitle));
        when(wikiLinksPort.wikiPage(CALLER_ID, WIKI_ID)).thenReturn(Optional.of(linkTitle));
        KnowledgeGapDetailResponse expected = closedDetailOf(
                TOPIC_ID,
                "VPN handshake timeout",
                departmentId == null ? null : new GapDepartmentResponse(departmentId, "IT Support"),
                assigneeId == null ? null : new GapPersonResponse(assigneeId, "Assignee"),
                dueDate,
                "Caller",
                new KnowledgeGapLinkResponse(linkType, linkId, linkTitle));
        when(queryService.detail(caller, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService(CLOSED_AT)
                .close(caller, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(linkType, linkId));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(topic.getClosedAt()).isEqualTo(CLOSED_AT);
        assertThat(topic.getClosedBy()).isEqualTo(CALLER_ID);
        assertThat(topic.getLinkType()).isEqualTo(linkType);
        assertThat(topic.getLinkId()).isEqualTo(linkId);
        assertThat(topic.getLinkTitle()).isEqualTo(linkTitle);

        // AC-005.2: assignee, due date, assignment metadata and signal metadata stay intact.
        assertThat(topic.getAssigneeId()).isEqualTo(assigneeId);
        assertThat(topic.getDueDate()).isEqualTo(dueDate);
        assertThat(topic.getAssignedBy()).isEqualTo(assigneeId != null ? ASSIGNER_ID : null);
        assertThat(topic.getAssignedAt()).isEqualTo(assigneeId != null ? ASSIGNED_AT : null);
        assertThat(topic.getSignalCount()).isEqualTo(5);
        assertThat(topic.getLastSignalAt()).isEqualTo(LAST_SIGNAL_AT);

        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(topics).save(topic);
        verify(queryService).detail(caller, TOPIC_ID.toString());
        if (linkType == GapLinkType.SOLUTION) {
            verify(solutionLinksPort).solution(CALLER_ID, SOLUTION_ID);
            verifyNoInteractions(wikiLinksPort);
        } else {
            verify(wikiLinksPort).wikiPage(CALLER_ID, WIKI_ID);
            verifyNoInteractions(solutionLinksPort);
        }
        verifyNoInteractions(events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("incompleteRequests")
    void rejectsMissingLinkTypeOrLinkIdWith400Msg01BeforeLoadingTopic_Edge25_AC_005_3(
            String label, CloseKnowledgeGapRequest request, String expectedField) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);

        if (expectedField == null) {
            assertThatThrownBy(() -> commandService(CLOSED_AT).close(km, TOPIC_ID.toString(), request))
                    .isInstanceOf(InvalidFieldsException.class)
                    .satisfies(error -> {
                        InvalidFieldsException invalid = (InvalidFieldsException) error;
                        assertThat(invalid.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(invalid.getCode()).isEqualTo("MSG01");
                        assertThat(invalid.getErrors()).hasSize(2);
                    });
        } else {
            assertThatThrownBy(() -> commandService(CLOSED_AT).close(km, TOPIC_ID.toString(), request))
                    .isInstanceOf(MessageCodeException.class)
                    .satisfies(error -> {
                        MessageCodeException coded = (MessageCodeException) error;
                        assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(coded.getCode()).isEqualTo("MSG01");
                        assertThat(coded.getField()).isEqualTo(expectedField);
                        assertThat(coded.getParams()).containsEntry("field_name", expectedField);
                    });
        }

        verifyNoInteractions(topics, membershipLookup, solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unopenableLinks")
    void rejectsUnopenableLinkOrMissingLinkPortWith400MsgNewKg3WithoutReturningHiddenTitle_Edge23_AC_005_3(
            String label, GapLinkType linkType, boolean portRegistered) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(solutionLinksPort.solution(CALLER_ID, HIDDEN_LINK_ID)).thenReturn(Optional.empty());
        when(wikiLinksPort.wikiPage(CALLER_ID, HIDDEN_LINK_ID)).thenReturn(Optional.empty());
        if (!portRegistered) {
            // OD7 / OD8 fail-closed defaults: no adapter bean registered.
            solutionLinksPort = null;
            wikiLinksPort = null;
        }

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(linkType, HIDDEN_LINK_ID)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG_NEW_KG_3");
                    assertThat(coded.getField()).isEqualTo("linkId");
                    assertThat(coded.getParams()).isEmpty();
                });

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.getClosedAt()).isNull();
        assertThat(topic.getClosedBy()).isNull();
        assertThat(topic.getLinkType()).isNull();
        assertThat(topic.getLinkId()).isNull();
        assertThat(topic.getLinkTitle()).isNull();
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void rejectsAlreadyClosedTopicWith409MsgNewKg2BeforeCheckingLink_Edge25_AC_005_4() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic closed = closedTopic(TOPIC_ID, DEPT_A, "Already resolved");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(closed));

        // Even with an unopenable link, 409 MSG_NEW_KG_2 must win per the command error order.
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                km,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, HIDDEN_LINK_ID)))
                .isInstanceOf(KnowledgeGapClosedException.class)
                .satisfies(error -> {
                    KnowledgeGapClosedException coded = (KnowledgeGapClosedException) error;
                    assertThat(coded.getCode()).isEqualTo("MSG_NEW_KG_2");
                    assertThat(coded.getParams()).isEmpty();
                });

        assertThat(closed.getLinkId()).isEqualTo(EXISTING_LINK_ID);
        assertThat(closed.getLinkTitle()).isEqualTo("Existing Fix");
        verify(topics, never()).save(any());
        verifyNoInteractions(solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @Test
    void rejectsCallerNeitherAssigneeNorManagerWith403Msg08BeforeClosedAndLinkChecks_AC_005_5() {
        // Ticket Resolver without PM/KM role who still sees DEPT_A via project membership, but is not the assignee.
        // 403 MSG08 must fire before 409 MSG_NEW_KG_2 and before link lookup, storing nothing.
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of(PM_OF_DEPT_A));

        KnowledgeGapTopic closed = closedTopic(TOPIC_ID, DEPT_A, "Assigned to someone else");
        ReflectionTestUtils.setField(closed, "assigneeId", OTHER_USER_ID);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(closed));

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                resolver,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(closed.getLinkId()).isEqualTo(EXISTING_LINK_ID);
        verify(topics, never()).save(any());
        verifyNoInteractions(solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("topicsThatAreNotFound")
    void rejectsOutOfScopeUnknownAndNonUuidTopicWith404Msg04BeforeCloseAndLinkChecks_AC_005_5(
            String label, Role role, List<ProjectMembership> memberships, KnowledgeGapTopic topic, String gapId) {
        TSolveUser caller = user(role);
        GapStatus statusBefore = topic == null ? null : topic.getStatus();
        UUID linkBefore = topic == null ? null : topic.getLinkId();
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(memberships);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.ofNullable(topic));

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(caller, gapId, new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        if (!gapId.equals(TOPIC_ID.toString())) {
            verify(topics, never()).findByIdForUpdate(any());
            verifyNoInteractions(membershipLookup);
        }
        if (topic != null) {
            assertThat(topic.getStatus()).isEqualTo(statusBefore);
            assertThat(topic.getLinkId()).isEqualTo(linkBefore);
        }
        verify(topics, never()).save(any());
        verifyNoInteractions(solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @Test
    void entityCloseRejectsAlreadyClosedAndNullArgumentsWithoutMutatingStatus_AC_005_4_AC_005_6() {
        KnowledgeGapTopic open = openTopic(TOPIC_ID, DEPT_A, "VPN issue", CALLER_ID, DUE_DATE);

        assertThatThrownBy(() -> open.close(null, SOLUTION_ID, "Title", CALLER_ID, CLOSED_AT))
                .isInstanceOf(NullPointerException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);

        assertThatThrownBy(() -> open.close(GapLinkType.SOLUTION, null, "Title", CALLER_ID, CLOSED_AT))
                .isInstanceOf(NullPointerException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);

        assertThatThrownBy(() -> open.close(GapLinkType.SOLUTION, SOLUTION_ID, null, CALLER_ID, CLOSED_AT))
                .isInstanceOf(NullPointerException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);

        assertThatThrownBy(() -> open.close(GapLinkType.SOLUTION, SOLUTION_ID, "Title", null, CLOSED_AT))
                .isInstanceOf(NullPointerException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);

        assertThatThrownBy(() -> open.close(GapLinkType.SOLUTION, SOLUTION_ID, "Title", CALLER_ID, null))
                .isInstanceOf(NullPointerException.class);
        assertThat(open.getStatus()).isEqualTo(GapStatus.OPEN);

        open.close(GapLinkType.SOLUTION, SOLUTION_ID, "Title", CALLER_ID, CLOSED_AT);
        assertThatThrownBy(() -> open.close(GapLinkType.WIKI_PAGE, WIKI_ID, "Other", CALLER_ID, CLOSED_AT))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Stream<Arguments> closers() {
        return Stream.of(
                Arguments.of(
                        "ticket resolver closes own topic with a Solution",
                        Role.TICKET_RESOLVER,
                        List.of(),
                        DEPT_A,
                        CALLER_ID,
                        DUE_DATE,
                        GapLinkType.SOLUTION,
                        SOLUTION_ID,
                        "VPN Fix Runbook"),
                Arguments.of(
                        "project manager closes a department topic with a Wiki page",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        DEPT_A,
                        OTHER_USER_ID,
                        DUE_DATE,
                        GapLinkType.WIKI_PAGE,
                        WIKI_ID,
                        "SSO Login Guide"),
                Arguments.of(
                        "knowledge manager closes an unassigned No Department topic",
                        Role.KNOWLEDGE_MANAGER,
                        List.of(),
                        null,
                        null,
                        null,
                        GapLinkType.WIKI_PAGE,
                        WIKI_ID,
                        "SSO Login Guide"));
    }

    private static Stream<Arguments> incompleteRequests() {
        return Stream.of(
                Arguments.of("no link type", new CloseKnowledgeGapRequest(null, SOLUTION_ID), "linkType"),
                Arguments.of("no link id", new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, null), "linkId"),
                Arguments.of("neither", new CloseKnowledgeGapRequest(null, null), null),
                Arguments.of("no request body", null, null));
    }

    private static Stream<Arguments> unopenableLinks() {
        return Stream.of(
                Arguments.of("Solution the caller cannot open", GapLinkType.SOLUTION, true),
                Arguments.of("Wiki page the caller cannot open", GapLinkType.WIKI_PAGE, true),
                Arguments.of("no Solution port registered", GapLinkType.SOLUTION, false),
                Arguments.of("no Wiki port registered", GapLinkType.WIKI_PAGE, false));
    }

    private static Stream<Arguments> topicsThatAreNotFound() {
        String topicId = TOPIC_ID.toString();
        return Stream.of(
                Arguments.of(
                        "ticket resolver and a topic assigned to someone else",
                        Role.TICKET_RESOLVER,
                        List.of(),
                        openTopic(TOPIC_ID, DEPT_A, "Not mine", OTHER_USER_ID, DUE_DATE),
                        topicId),
                Arguments.of(
                        "PM of another department and an unassigned topic",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        closedTopic(TOPIC_ID, DEPT_B, "Other department topic"),
                        topicId),
                Arguments.of(
                        "PM and an unassigned No Department topic",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, null, "No department topic", null, null),
                        topicId),
                Arguments.of("unknown topic id", Role.PROJECT_MANAGER, List.of(PM_OF_DEPT_A), null, topicId),
                Arguments.of("not a UUID", Role.KNOWLEDGE_MANAGER, List.of(), null, "abc"),
                Arguments.of("malformed UUID", Role.KNOWLEDGE_MANAGER, List.of(), null, "1-1-1-1-1"),
                Arguments.of("empty id", Role.KNOWLEDGE_MANAGER, List.of(), null, ""),
                Arguments.of("blank id", Role.KNOWLEDGE_MANAGER, List.of(), null, "   "));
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

    private GapPorts ports() {
        return new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, solutionLinksPort),
                provider(GapWikiLinks.class, wikiLinksPort),
                provider(GapWorkspaceZone.class, null),
                provider(GapDepartmentNames.class, null),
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
        ReflectionTestUtils.setField(topic, "signalCount", 5);
        ReflectionTestUtils.setField(topic, "lastSignalAt", LAST_SIGNAL_AT);
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "assignedBy", assigneeId != null ? ASSIGNER_ID : null);
        ReflectionTestUtils.setField(topic, "assignedAt", assigneeId != null ? ASSIGNED_AT : null);
        ReflectionTestUtils.setField(topic, "createdAt", CREATED_AT);
        return topic;
    }

    private static KnowledgeGapTopic closedTopic(UUID id, UUID departmentId, String title) {
        KnowledgeGapTopic topic = openTopic(id, departmentId, title, null, null);
        ReflectionTestUtils.setField(topic, "status", GapStatus.CLOSED);
        ReflectionTestUtils.setField(topic, "closedAt", ASSIGNED_AT);
        ReflectionTestUtils.setField(topic, "closedBy", ASSIGNER_ID);
        ReflectionTestUtils.setField(topic, "linkType", GapLinkType.SOLUTION);
        ReflectionTestUtils.setField(topic, "linkId", EXISTING_LINK_ID);
        ReflectionTestUtils.setField(topic, "linkTitle", "Existing Fix");
        return topic;
    }

    private static KnowledgeGapDetailResponse closedDetailOf(
            UUID id,
            String title,
            GapDepartmentResponse department,
            GapPersonResponse assignee,
            LocalDate dueDate,
            String closedBy,
            KnowledgeGapLinkResponse link) {
        return new KnowledgeGapDetailResponse(
                id,
                title,
                department,
                GapStatus.CLOSED,
                false,
                5,
                5,
                LAST_SIGNAL_AT,
                assignee,
                dueDate,
                false,
                CREATED_AT,
                List.of(),
                CLOSED_AT,
                closedBy,
                link,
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
