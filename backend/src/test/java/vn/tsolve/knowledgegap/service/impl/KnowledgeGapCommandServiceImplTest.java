package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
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
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.knowledgegap.service.KnowledgeGapQueryService;

class KnowledgeGapCommandServiceImplTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant LAST_SIGNAL_AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-10T05:00:00Z");

    private static final UUID CALLER_ID = UUID.fromString("15000000-0000-0000-0000-000000000001");
    private static final UUID TOPIC_ID = UUID.fromString("15000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_A = UUID.fromString("15000000-0000-0000-0000-000000000020");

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
    void acceptsA120CharacterTitleOutsideTheBmp_AC_007_1_BUG_446() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(CALLER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_A, "IT Support", ProjectRole.PROJECT_MANAGER)));

        KnowledgeGapTopic topic = openTopic(TOPIC_ID, DEPT_A, "Original title");
        when(topics.findByIdForUpdate(TOPIC_ID)).thenReturn(Optional.of(topic));

        String emoji120 = "\uD83D\uDE80".repeat(120);
        assertThat(emoji120.codePointCount(0, emoji120.length())).isEqualTo(120);
        assertThat(emoji120.length()).isEqualTo(240);

        KnowledgeGapDetailResponse expected = detailOf(TOPIC_ID, emoji120);
        when(queryService.detail(pm, TOPIC_ID.toString())).thenReturn(expected);

        KnowledgeGapDetailResponse actual =
                commandService().rename(pm, TOPIC_ID.toString(), new RenameKnowledgeGapRequest("  " + emoji120 + "  "));

        assertThat(actual).isEqualTo(expected);
        assertThat(topic.getTitle()).isEqualTo(emoji120);
        verify(topics).findByIdForUpdate(TOPIC_ID);
        verify(topics).save(topic);
        verify(queryService).detail(pm, TOPIC_ID.toString());
        verifyNoInteractions(events);
    }

    @Test
    void refuses121CharactersOutsideTheBmp_AC_007_2_BUG_446() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        KnowledgeGapCommandServiceImpl svc = commandService();
        String emoji121 = "\uD83D\uDE80".repeat(121);
        assertThat(emoji121.codePointCount(0, emoji121.length())).isEqualTo(121);

        List<RenameKnowledgeGapRequest> tooLongRequests = List.of(
                new RenameKnowledgeGapRequest(emoji121), new RenameKnowledgeGapRequest("   " + emoji121 + "   "));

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

    private static KnowledgeGapTopic openTopic(UUID id, UUID departmentId, String title) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", GapStatus.OPEN);
        ReflectionTestUtils.setField(topic, "signalCount", 5);
        ReflectionTestUtils.setField(topic, "lastSignalAt", LAST_SIGNAL_AT);
        ReflectionTestUtils.setField(topic, "createdAt", CREATED_AT);
        return topic;
    }

    private static KnowledgeGapDetailResponse detailOf(UUID id, String title) {
        return new KnowledgeGapDetailResponse(
                id,
                title,
                new GapDepartmentResponse(DEPT_A, "IT Support"),
                GapStatus.OPEN,
                false,
                5,
                5,
                LAST_SIGNAL_AT,
                null,
                null,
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
