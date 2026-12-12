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
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.RenameKnowledgeGapRequest;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

class KnowledgeGapRenameTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant LAST_SIGNAL_AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-10T05:00:00Z");
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 12, 20);

    private static final UUID CALLER_ID = UUID.fromString("14000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("14000000-0000-0000-0000-000000000002");
    private static final UUID TOPIC_ID = UUID.fromString("14000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_A = UUID.fromString("14000000-0000-0000-0000-000000000020");
    private static final UUID DEPT_B = UUID.fromString("14000000-0000-0000-0000-000000000021");
    private static final UUID LINK_ID = UUID.fromString("14000000-0000-0000-0000-000000000030");

    private KnowledgeGapTopicRepository topics;
    private ProjectMembershipLookup membershipLookup;
    private UserListService userListService;
    private KnowledgeGapQueryService queryService;
    private ApplicationEventPublisher events;
    private GapScopeResolver scopeResolver;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        membershipLookup = mock(ProjectMembershipLookup.class);
        userListService = mock(UserListService.class);
        queryService = mock(KnowledgeGapQueryService.class);
        events = mock(ApplicationEventPublisher.class);
        scopeResolver = new GapScopeResolver(membershipLookup);
    }

    @Test
    void renamesOpenTopicWithTrimmedTitleUsingWriteLockAndReturnsDetail_AC_007_1() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "How do I reconnect VPN?", OTHER_USER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));

        KnowledgeGapDetailResponse expected = detailOf(
                TOPIC_ID,
                "VPN reconnect drops after sleep",
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                GapStatus.OPEN,
                new GapPersonResponse(OTHER_USER_ID, "Alice Nguyen"),
                DUE_DATE,
                null);
        when(queryService.detail(pm, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService()
                .rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("  VPN reconnect drops after sleep\t "));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getTitle()).isEqualTo("VPN reconnect drops after sleep");
        assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(topic.getAssigneeId()).isEqualTo(OTHER_USER_ID);
        assertThat(topic.getDueDate()).isEqualTo(DUE_DATE);
        assertThat(topic.getSignalCount()).isEqualTo(5);
        assertThat(topic.getLastSignalAt()).isEqualTo(LAST_SIGNAL_AT);

        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(topics).save(topic);
        verify(queryService).detail(pm, TOPIC_ID.toString());
        verifyNoInteractions(events);
    }

    @Test
    void renamesClosedAndNoDepartmentTopicsByKnowledgeManagerAndAccepts120CharsAfterTrim_AC_007_1() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        String exact120 = "a".repeat(120);
        KnowledgeGapTopic closed = closedTopic(TOPIC_ID, DEPT_A, "Old closed title");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(closed));
        KnowledgeGapDetailResponse expectedClosed = detailOf(
                TOPIC_ID,
                exact120,
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                GapStatus.CLOSED,
                null,
                null,
                new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, LINK_ID, "Existing Fix"));
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expectedClosed);

        KnowledgeGapDetailResponse actualClosed = commandService()
                .rename(km, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("   " + exact120 + "\t "));

        assertThat(actualClosed).isEqualTo(expectedClosed);
        assertThat(closed.getTitle()).isEqualTo(exact120);
        assertThat(closed.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(closed.getLinkId()).isEqualTo(LINK_ID);

        KnowledgeGapTopic noDept = openTopic(TOPIC_ID, null, "Office badge", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(noDept));
        KnowledgeGapDetailResponse expectedNoDept =
                detailOf(TOPIC_ID, "Office badge replacement", null, GapStatus.OPEN, null, null, null);
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expectedNoDept);

        KnowledgeGapDetailResponse actualNoDept = commandService()
                .rename(km, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("Office badge replacement"));

        assertThat(actualNoDept).isEqualTo(expectedNoDept);
        assertThat(noDept.getTitle()).isEqualTo("Office badge replacement");
        verifyNoInteractions(events);
    }

    @Test
    void storesHtmlLikeTitleLiterallyAsText_Edge29_AC_007_1() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "Original title", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        String scriptTitle = "<script>alert(1)</script>";
        KnowledgeGapDetailResponse expected = detailOf(
                TOPIC_ID,
                scriptTitle,
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                GapStatus.OPEN,
                null,
                null,
                null);
        when(queryService.detail(km, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual = commandService()
                .rename(km, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("  " + scriptTitle + "  "));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getTitle()).isEqualTo(scriptTitle);
        verify(topics).save(topic);
        verifyNoInteractions(events);
    }

    @Test
    void rejectsNullEmptyAndWhitespaceOnlyTitlesWith400Msg01BeforeLoadingTopic_Edge29_AC_007_2() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        KnowledgeGapCommandServiceImpl svc = commandService();

        List<RenameKnowledgeGapRequest> invalidRequests = List.of(
                new RenameKnowledgeGapRequest(null),
                new RenameKnowledgeGapRequest(""),
                new RenameKnowledgeGapRequest("   \t\n "),
                new RenameKnowledgeGapRequest(" ".repeat(150)));

        assertThatThrownBy(() -> svc.rename(km, TOPIC_ID.toString(), null))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG01");
                    assertThat(coded.getField()).isEqualTo("title");
                    assertThat(coded.getParams()).containsEntry("field_name", "title");
                });

        for (RenameKnowledgeGapRequest request : invalidRequests) {
            assertThatThrownBy(() -> svc.rename(km, TOPIC_ID.toString(), request))
                    .isInstanceOf(MessageCodeException.class)
                    .satisfies(error -> {
                        MessageCodeException coded = (MessageCodeException) error;
                        assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(coded.getCode()).isEqualTo("MSG01");
                        assertThat(coded.getField()).isEqualTo("title");
                        assertThat(coded.getParams()).containsEntry("field_name", "title");
                    });
        }

        verifyNoInteractions(topics, membershipLookup, queryService, events);
    }

    @Test
    void rejectsTitleLongerThan120CharactersAfterTrimWith400Msg02AndMaxLength120_Edge29_AC_007_2() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        KnowledgeGapCommandServiceImpl svc = commandService();

        List<RenameKnowledgeGapRequest> tooLongRequests = List.of(
                new RenameKnowledgeGapRequest("a".repeat(121)),
                new RenameKnowledgeGapRequest("   " + "b".repeat(121) + "   "));

        for (RenameKnowledgeGapRequest request : tooLongRequests) {
            assertThatThrownBy(() -> svc.rename(km, TOPIC_ID.toString(), request))
                    .isInstanceOf(MessageCodeException.class)
                    .satisfies(error -> {
                        MessageCodeException coded = (MessageCodeException) error;
                        assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(coded.getCode()).isEqualTo("MSG02");
                        assertThat(coded.getField()).isEqualTo("title");
                        assertThat(coded.getParams())
                                .containsEntry("field_name", "title")
                                .containsEntry("max_length", 120);
                    });
        }

        verifyNoInteractions(topics, membershipLookup, queryService, events);
    }

    @Test
    void rejectsProjectManagerSeeingTopicOnlyAsAssigneeWith403Msg08_AC_007_3() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic deptBTopic = openTopic(TOPIC_ID, DEPT_B, "Other department gap", CALLER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(deptBTopic));

        assertThatThrownBy(() -> commandService()
                        .rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("Attempted rename")))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(deptBTopic.getTitle()).isEqualTo("Other department gap");

        KnowledgeGapTopic noDeptAssigned = openTopic(TOPIC_ID, null, "No dept assigned to PM", CALLER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(noDeptAssigned));

        assertThatThrownBy(() -> commandService()
                        .rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("Attempted rename")))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(noDeptAssigned.getTitle()).isEqualTo("No dept assigned to PM");

        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void rejectsTicketResolverAssignedToTopicWith403Msg08_AC_007_3() {
        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());

        KnowledgeGapTopic assigned = openTopic(TOPIC_ID, DEPT_A, "Assigned to resolver", CALLER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(assigned));

        assertThatThrownBy(() -> commandService()
                        .rename(resolver, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("Resolver rename")))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(assigned.getTitle()).isEqualTo("Assigned to resolver");
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void rejectsOutOfScopeAndUnknownTopicWith404Msg04_AC_007_3() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic hidden = openTopic(TOPIC_ID, DEPT_B, "Hidden topic", OTHER_USER_ID, DUE_DATE);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(hidden));

        assertThatThrownBy(() ->
                        commandService().rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("New title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        KnowledgeGapTopic noDept = openTopic(TOPIC_ID, null, "Unassigned no dept", null, null);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(noDept));

        assertThatThrownBy(() ->
                        commandService().rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("New title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        TSolveUser resolver = user(Role.TICKET_RESOLVER);
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(List.of());
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(hidden));

        assertThatThrownBy(() -> commandService()
                        .rename(resolver, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("New title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() ->
                        commandService().rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("New title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class);

        assertThat(hidden.getTitle()).isEqualTo("Hidden topic");
        assertThat(noDept.getTitle()).isEqualTo("Unassigned no dept");
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1-1-1-1-1", "", "   "})
    void rejectsNonUuidGapIdWith404Msg04WithoutQueryingRepositories_AC_007_3(String rawId) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);

        assertThatThrownBy(() -> commandService().rename(km, rawId, new RenameKnowledgeGapRequest("Valid title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        verifyNoInteractions(topics, membershipLookup, queryService, events);
    }

    @Test
    void entityRenameTrimsAndRejectsNullBlankOrOver120WithoutMutatingTitle_Edge29_AC_007_1() {
        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "Original title", null, null);

        assertThatThrownBy(() -> topic.rename(null)).isInstanceOf(NullPointerException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        assertThatThrownBy(() -> topic.rename("   \t ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        assertThatThrownBy(() -> topic.rename("a".repeat(121))).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        topic.rename("  Updated title  ");
        assertThat(topic.getTitle()).isEqualTo("Updated title");
    }

    @Test
    void entityRenameCountsUnicodeCodePointsOutsideTheBmp_AC_007_1_AC_007_2_BUG_446() {
        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "Original title", null, null);
        String emoji120 = "\uD83D\uDE80".repeat(120);
        String emoji121 = "\uD83D\uDE80".repeat(121);

        assertThatThrownBy(() -> topic.rename(emoji121)).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        topic.rename("  " + emoji120 + "  ");
        assertThat(topic.getTitle()).isEqualTo(emoji120);
    }

    private KnowledgeGapCommandServiceImpl commandService() {
        return new KnowledgeGapCommandServiceImpl(
                topics,
                scopeResolver,
                ports(),
                queryService,
                events,
                provider(Clock.class, Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    private GapPorts ports() {
        return new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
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
        ReflectionTestUtils.setField(topic, "createdAt", CREATED_AT);
        return topic;
    }

    private static KnowledgeGapTopic closedTopic(UUID id, UUID departmentId, String title) {
        KnowledgeGapTopic topic = openTopic(id, departmentId, title, null, null);
        ReflectionTestUtils.setField(topic, "status", GapStatus.CLOSED);
        ReflectionTestUtils.setField(topic, "closedAt", LAST_SIGNAL_AT);
        ReflectionTestUtils.setField(topic, "closedBy", OTHER_USER_ID);
        ReflectionTestUtils.setField(topic, "linkType", GapLinkType.SOLUTION);
        ReflectionTestUtils.setField(topic, "linkId", LINK_ID);
        ReflectionTestUtils.setField(topic, "linkTitle", "Existing Fix");
        return topic;
    }

    private static KnowledgeGapDetailResponse detailOf(
            UUID id,
            String title,
            GapDepartmentResponse department,
            GapStatus status,
            GapPersonResponse assignee,
            LocalDate dueDate,
            KnowledgeGapLinkResponse link) {
        return new KnowledgeGapDetailResponse(
                id,
                title,
                department,
                status,
                false,
                5,
                5,
                LAST_SIGNAL_AT,
                assignee,
                dueDate,
                false,
                CREATED_AT,
                List.of(),
                status == GapStatus.CLOSED ? LAST_SIGNAL_AT : null,
                status == GapStatus.CLOSED ? "Other User" : null,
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
