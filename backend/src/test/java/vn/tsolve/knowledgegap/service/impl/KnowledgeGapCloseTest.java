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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    @Test
    void closesOpenTopicWithSolutionLinkByAssigneeAndKeepsAssignmentAndSignals_AC_005_1_AC_005_2() {
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", CALLER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(solutionLinksPort.solution(CALLER_ID, SOLUTION_ID)).thenReturn(Optional.of("VPN Fix Runbook"));

        KnowledgeGapDetailResponse expected = closedDetailOf(
                TOPIC_ID,
                "VPN handshake timeout",
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                new GapPersonResponse(CALLER_ID, "Caller"),
                DUE_DATE,
                "Caller",
                new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, SOLUTION_ID, "VPN Fix Runbook"));
        when(queryService.detail(resolver, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService(CLOSED_AT)
                .close(resolver, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(topic.getClosedAt()).isEqualTo(CLOSED_AT);
        assertThat(topic.getClosedBy()).isEqualTo(CALLER_ID);
        assertThat(topic.getLinkType()).isEqualTo(GapLinkType.SOLUTION);
        assertThat(topic.getLinkId()).isEqualTo(SOLUTION_ID);
        assertThat(topic.getLinkTitle()).isEqualTo("VPN Fix Runbook");

        // AC-005.2: assignee, due date, assignment metadata and signal metadata stay intact.
        assertThat(topic.getAssigneeId()).isEqualTo(CALLER_ID);
        assertThat(topic.getDueDate()).isEqualTo(DUE_DATE);
        assertThat(topic.getAssignedBy()).isEqualTo(ASSIGNER_ID);
        assertThat(topic.getAssignedAt()).isEqualTo(ASSIGNED_AT);
        assertThat(topic.getSignalCount()).isEqualTo(5);
        assertThat(topic.getLastSignalAt()).isEqualTo(LAST_SIGNAL_AT);

        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(solutionLinksPort).solution(CALLER_ID, SOLUTION_ID);
        verify(topics).save(topic);
        verify(queryService).detail(resolver, TOPIC_ID.toString());
        verifyNoInteractions(wikiLinksPort, events);
    }

    @Test
    void closesOpenTopicWithWikiPageLinkByProjectManagerAndKnowledgeManager_AC_005_1_AC_005_2() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic deptTopic = openTopic(TOPIC_ID, DEPT_A, "SSO login error", OTHER_USER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(deptTopic));
        when(wikiLinksPort.wikiPage(CALLER_ID, WIKI_ID)).thenReturn(Optional.of("SSO Login Guide"));

        KnowledgeGapDetailResponse expectedPm = closedDetailOf(
                TOPIC_ID,
                "SSO login error",
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                new GapPersonResponse(OTHER_USER_ID, "Other Assignee"),
                DUE_DATE,
                "Caller",
                new KnowledgeGapLinkResponse(GapLinkType.WIKI_PAGE, WIKI_ID, "SSO Login Guide"));
        when(queryService.detail(pm, TOPIC_ID.toString())).thenReturn(expectedPm);

        assertThat(commandService(CLOSED_AT)
                        .close(pm, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, WIKI_ID)))
                .isEqualTo(expectedPm);
        assertThat(deptTopic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(deptTopic.getClosedBy()).isEqualTo(CALLER_ID);
        assertThat(deptTopic.getLinkType()).isEqualTo(GapLinkType.WIKI_PAGE);
        assertThat(deptTopic.getLinkId()).isEqualTo(WIKI_ID);
        assertThat(deptTopic.getLinkTitle()).isEqualTo("SSO Login Guide");
        assertThat(deptTopic.getAssigneeId()).isEqualTo(OTHER_USER_ID);
        assertThat(deptTopic.getDueDate()).isEqualTo(DUE_DATE);

        // Knowledge Manager closes an unassigned No Department topic with a Wiki page.
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());
        KnowledgeGapTopic noDeptTopic = openTopic(TOPIC_ID, null, "Office badge reset", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(noDeptTopic));
        KnowledgeGapDetailResponse expectedKm = closedDetailOf(
                TOPIC_ID,
                "Office badge reset",
                null,
                null,
                null,
                "Caller",
                new KnowledgeGapLinkResponse(GapLinkType.WIKI_PAGE, WIKI_ID, "SSO Login Guide"));
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expectedKm);

        assertThat(commandService(CLOSED_AT)
                        .close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, WIKI_ID)))
                .isEqualTo(expectedKm);
        assertThat(noDeptTopic.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(noDeptTopic.getAssigneeId()).isNull();
        assertThat(noDeptTopic.getDueDate()).isNull();

        verifyNoInteractions(solutionLinksPort, events);
    }

    @Test
    void rejectsMissingLinkTypeOrLinkIdWith400Msg01BeforeLoadingTopic_Edge25_AC_005_3() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        KnowledgeGapCommandServiceImpl svc = commandService(CLOSED_AT);

        assertThatThrownBy(() -> svc.close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(null, SOLUTION_ID)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG01");
                    assertThat(coded.getField()).isEqualTo("linkType");
                    assertThat(coded.getParams()).containsEntry("field_name", "linkType");
                });

        assertThatThrownBy(() ->
                        svc.close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, null)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG01");
                    assertThat(coded.getField()).isEqualTo("linkId");
                    assertThat(coded.getParams()).containsEntry("field_name", "linkId");
                });

        assertThatThrownBy(() -> svc.close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(null, null)))
                .isInstanceOf(InvalidFieldsException.class)
                .satisfies(error -> {
                    InvalidFieldsException invalid = (InvalidFieldsException) error;
                    assertThat(invalid.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(invalid.getCode()).isEqualTo("MSG01");
                    assertThat(invalid.getErrors()).hasSize(2);
                });

        assertThatThrownBy(() -> svc.close(km, TOPIC_ID.toString(), null))
                .isInstanceOf(InvalidFieldsException.class)
                .satisfies(error -> {
                    InvalidFieldsException invalid = (InvalidFieldsException) error;
                    assertThat(invalid.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(invalid.getCode()).isEqualTo("MSG01");
                    assertThat(invalid.getErrors()).hasSize(2);
                });

        verifyNoInteractions(topics, membershipLookup, solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @Test
    void rejectsUnopenableSolutionLinkWith400MsgNewKg3WithoutReturningHiddenTitle_Edge23_AC_005_3() {
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", CALLER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(solutionLinksPort.solution(CALLER_ID, HIDDEN_LINK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                resolver,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, HIDDEN_LINK_ID)))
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
        verifyNoInteractions(wikiLinksPort, queryService, events);
    }

    @Test
    void rejectsUnopenableWikiPageAndFailsClosedWhenLinkPortsHaveNoBeans_Edge23_AC_005_3() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "VPN handshake timeout", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        when(wikiLinksPort.wikiPage(CALLER_ID, HIDDEN_LINK_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                km,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, HIDDEN_LINK_ID)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG_NEW_KG_3");
                    assertThat(coded.getParams()).isEmpty();
                });

        // No adapter beans registered (OD7 / OD8 fail-closed defaults): both link types answer 400 MSG_NEW_KG_3.
        solutionLinksPort = null;
        wikiLinksPort = null;
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                km,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error ->
                        assertThat(((MessageCodeException) error).getCode()).isEqualTo("MSG_NEW_KG_3"));
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(km, TOPIC_ID.toString(), new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, WIKI_ID)))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error ->
                        assertThat(((MessageCodeException) error).getCode()).isEqualTo("MSG_NEW_KG_3"));

        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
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
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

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

    @Test
    void rejectsOutOfScopeAndUnknownTopicWith404Msg04BeforeCloseAndLinkChecks_AC_005_5() {
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic otherAssigned = openTopic(TOPIC_ID, DEPT_A, "Not mine", OTHER_USER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(otherAssigned));
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                resolver,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        // PM of DEPT_A attempting to close an unassigned DEPT_B topic (even closed) -> 404 MSG04 (not 403/409).
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));
        KnowledgeGapTopic hidden = closedTopic(TOPIC_ID, DEPT_B, "Other department topic");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(hidden));
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                pm,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        // PM of DEPT_A attempting to close an unassigned No Department topic -> 404 MSG04.
        KnowledgeGapTopic noDept = openTopic(TOPIC_ID, null, "No department topic", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(noDept));
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                pm,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        // Unknown topic id -> 404 MSG04.
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(
                                pm,
                                TOPIC_ID.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        assertThat(otherAssigned.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(noDept.getStatus()).isEqualTo(GapStatus.OPEN);
        verify(topics, never()).save(any());
        verifyNoInteractions(solutionLinksPort, wikiLinksPort, queryService, events);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1-1-1-1-1", "", "   "})
    void rejectsNonUuidGapIdWith404Msg04WithoutQueryingRepositories_AC_005_5(String rawId) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);

        assertThatThrownBy(() -> commandService(CLOSED_AT)
                        .close(km, rawId, new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_ID)))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        verifyNoInteractions(topics, membershipLookup, solutionLinksPort, wikiLinksPort, queryService, events);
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
