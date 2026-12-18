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
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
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

    private static final ProjectMembership PM_OF_DEPT_A =
            new ProjectMembership(UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER);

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

    @ParameterizedTest(name = "{0}")
    @MethodSource("renames")
    void renamesTopicWithTrimmedTitleUsingWriteLockAndReturnsDetailWithoutTouchingTheRest_Edge29_AC_007_1_BUG_446(
            String label,
            Role role,
            List<ProjectMembership> memberships,
            KnowledgeGapTopic topic,
            String requestedTitle,
            String expectedTitle) {
        TSolveUser caller = user(role);
        GapStatus statusBefore = topic.getStatus();
        UUID assigneeBefore = topic.getAssigneeId();
        LocalDate dueDateBefore = topic.getDueDate();
        UUID linkBefore = topic.getLinkId();
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(memberships);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));
        KnowledgeGapDetailResponse expected = detailOf(topic, expectedTitle);
        when(queryService.detail(caller, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual =
                commandService().rename(caller, TOPIC_ID.toString(), new RenameKnowledgeGapRequest(requestedTitle));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getTitle()).isEqualTo(expectedTitle);
        assertThat(topic.getStatus()).isEqualTo(statusBefore);
        assertThat(topic.getAssigneeId()).isEqualTo(assigneeBefore);
        assertThat(topic.getDueDate()).isEqualTo(dueDateBefore);
        assertThat(topic.getLinkId()).isEqualTo(linkBefore);
        assertThat(topic.getSignalCount()).isEqualTo(5);
        assertThat(topic.getLastSignalAt()).isEqualTo(LAST_SIGNAL_AT);
        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(topics).save(topic);
        verify(queryService).detail(caller, TOPIC_ID.toString());
        verifyNoInteractions(events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTitles")
    void rejectsMissingBlankOrOver120CodePointTitlesWith400Msg01Or02BeforeLoadingTopic_Edge29_AC_007_2_BUG_446(
            String label, RenameKnowledgeGapRequest request, String expectedCode) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);

        assertThatThrownBy(() -> commandService().rename(km, TOPIC_ID.toString(), request))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo(expectedCode);
                    assertThat(coded.getField()).isEqualTo("title");
                    assertThat(coded.getParams()).containsEntry("field_name", "title");
                    if ("MSG02".equals(expectedCode)) {
                        assertThat(coded.getParams()).containsEntry("max_length", 120);
                    }
                });

        verifyNoInteractions(topics, membershipLookup, queryService, events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("callersWhoMayNotManage")
    void rejectsCallerWhoSeesTopicOnlyAsAssigneeWith403Msg08_AC_007_3(
            String label, Role role, List<ProjectMembership> memberships, KnowledgeGapTopic topic) {
        TSolveUser caller = user(role);
        String titleBefore = topic.getTitle();
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(memberships);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));

        assertThatThrownBy(() ->
                        commandService().rename(caller, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("Renamed")))
                .isInstanceOf(AccessDeniedException.class);

        assertThat(topic.getTitle()).isEqualTo(titleBefore);
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("topicsThatAreNotFound")
    void rejectsOutOfScopeUnknownAndNonUuidTopicWith404Msg04_AC_007_3(
            String label, Role role, List<ProjectMembership> memberships, KnowledgeGapTopic topic, String gapId) {
        TSolveUser caller = user(role);
        String titleBefore = topic == null ? null : topic.getTitle();
        when(membershipLookup.findProjects(CALLER_ID)).thenReturn(memberships);
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.ofNullable(topic));

        assertThatThrownBy(() -> commandService().rename(caller, gapId, new RenameKnowledgeGapRequest("New title")))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> assertThat(((KnowledgeGapNotFoundException) error).getCode())
                        .isEqualTo("MSG04"));

        if (!gapId.equals(TOPIC_ID.toString())) {
            verify(topics, never()).findByIdForUpdate(any());
            verifyNoInteractions(membershipLookup);
        }
        if (topic != null) {
            assertThat(topic.getTitle()).isEqualTo(titleBefore);
        }
        verify(topics, never()).save(any());
        verifyNoInteractions(queryService, events);
    }

    @Test
    void
            entityRenameTrimsCountsCodePointsAndRejectsNullBlankOrOver120WithoutMutatingTitle_Edge29_AC_007_1_AC_007_2_BUG_446() {
        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "Original title", null, null);
        String emoji120 = "🚀".repeat(120);
        String emoji121 = "🚀".repeat(121);

        assertThatThrownBy(() -> topic.rename(null)).isInstanceOf(NullPointerException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        assertThatThrownBy(() -> topic.rename("   \t ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        assertThatThrownBy(() -> topic.rename("a".repeat(121))).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        assertThatThrownBy(() -> topic.rename(emoji121)).isInstanceOf(IllegalArgumentException.class);
        assertThat(topic.getTitle()).isEqualTo("Original title");

        topic.rename("  Updated title  ");
        assertThat(topic.getTitle()).isEqualTo("Updated title");

        topic.rename("  " + emoji120 + "  ");
        assertThat(topic.getTitle()).isEqualTo(emoji120);
    }

    private static Stream<Arguments> renames() {
        String exact120 = "a".repeat(120);
        String scriptTitle = "<script>alert(1)</script>";
        String emoji120 = "🚀".repeat(120);
        return Stream.of(
                Arguments.of(
                        "project manager trims the title of an open assigned topic",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, DEPT_A, "How do I reconnect VPN?", OTHER_USER_ID, DUE_DATE),
                        "  VPN reconnect drops after sleep\t ",
                        "VPN reconnect drops after sleep"),
                Arguments.of(
                        "knowledge manager renames a closed topic to exactly 120 characters",
                        Role.KNOWLEDGE_MANAGER,
                        List.of(),
                        closedTopic(TOPIC_ID, DEPT_A, "Old closed title"),
                        "   " + exact120 + "\t ",
                        exact120),
                Arguments.of(
                        "knowledge manager renames a No Department topic",
                        Role.KNOWLEDGE_MANAGER,
                        List.of(),
                        openTopic(TOPIC_ID, null, "Office badge", null, null),
                        "Office badge replacement",
                        "Office badge replacement"),
                Arguments.of(
                        "HTML-like title is stored literally as text",
                        Role.KNOWLEDGE_MANAGER,
                        List.of(),
                        openTopic(TOPIC_ID, DEPT_A, "Original title", null, null),
                        "  " + scriptTitle + "  ",
                        scriptTitle),
                Arguments.of(
                        "120 code points outside the BMP are accepted",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, DEPT_A, "Original title", null, null),
                        "  " + emoji120 + "  ",
                        emoji120));
    }

    private static Stream<Arguments> invalidTitles() {
        String emoji121 = "🚀".repeat(121);
        return Stream.of(
                Arguments.of("no request body", null, "MSG01"),
                Arguments.of("no title", new RenameKnowledgeGapRequest(null), "MSG01"),
                Arguments.of("empty title", new RenameKnowledgeGapRequest(""), "MSG01"),
                Arguments.of("whitespace title", new RenameKnowledgeGapRequest("   \t\n "), "MSG01"),
                Arguments.of("150 spaces", new RenameKnowledgeGapRequest(" ".repeat(150)), "MSG01"),
                Arguments.of("121 characters", new RenameKnowledgeGapRequest("a".repeat(121)), "MSG02"),
                Arguments.of(
                        "121 characters after trim",
                        new RenameKnowledgeGapRequest("   " + "b".repeat(121) + "   "),
                        "MSG02"),
                Arguments.of("121 code points outside the BMP", new RenameKnowledgeGapRequest(emoji121), "MSG02"),
                Arguments.of(
                        "121 code points outside the BMP after trim",
                        new RenameKnowledgeGapRequest("   " + emoji121 + "   "),
                        "MSG02"));
    }

    private static Stream<Arguments> callersWhoMayNotManage() {
        return Stream.of(
                Arguments.of(
                        "project manager sees an other-department topic as assignee",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, DEPT_B, "Other department gap", CALLER_ID, DUE_DATE)),
                Arguments.of(
                        "project manager sees a No Department topic as assignee",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, null, "No dept assigned to PM", CALLER_ID, DUE_DATE)),
                Arguments.of(
                        "ticket resolver assigned to the topic",
                        Role.TICKET_RESOLVER,
                        List.of(),
                        openTopic(TOPIC_ID, DEPT_A, "Assigned to resolver", CALLER_ID, DUE_DATE)));
    }

    private static Stream<Arguments> topicsThatAreNotFound() {
        String topicId = TOPIC_ID.toString();
        return Stream.of(
                Arguments.of(
                        "PM and an other-department topic assigned to someone else",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, DEPT_B, "Hidden topic", OTHER_USER_ID, DUE_DATE),
                        topicId),
                Arguments.of(
                        "PM and an unassigned No Department topic",
                        Role.PROJECT_MANAGER,
                        List.of(PM_OF_DEPT_A),
                        openTopic(TOPIC_ID, null, "Unassigned no dept", null, null),
                        topicId),
                Arguments.of(
                        "ticket resolver and a topic assigned to someone else",
                        Role.TICKET_RESOLVER,
                        List.of(),
                        openTopic(TOPIC_ID, DEPT_B, "Hidden topic", OTHER_USER_ID, DUE_DATE),
                        topicId),
                Arguments.of("unknown topic id", Role.PROJECT_MANAGER, List.of(PM_OF_DEPT_A), null, topicId),
                Arguments.of("not a UUID", Role.KNOWLEDGE_MANAGER, List.of(), null, "abc"),
                Arguments.of("malformed UUID", Role.KNOWLEDGE_MANAGER, List.of(), null, "1-1-1-1-1"),
                Arguments.of("empty id", Role.KNOWLEDGE_MANAGER, List.of(), null, ""),
                Arguments.of("blank id", Role.KNOWLEDGE_MANAGER, List.of(), null, "   "));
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

    private static KnowledgeGapDetailResponse detailOf(KnowledgeGapTopic topic, String title) {
        return new KnowledgeGapDetailResponse(
                topic.getId(),
                title,
                topic.getDepartmentId() == null
                        ? null
                        : new GapDepartmentResponse(topic.getDepartmentId(), "IT Support"),
                topic.getStatus(),
                false,
                5,
                5,
                LAST_SIGNAL_AT,
                null,
                topic.getDueDate(),
                false,
                CREATED_AT,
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
