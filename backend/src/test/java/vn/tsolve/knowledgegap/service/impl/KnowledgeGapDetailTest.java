package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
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
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapExampleResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapLinkResponse;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapNotFoundException;
import vn.tsolve.knowledgegap.mapper.KnowledgeGapMapper;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;

class KnowledgeGapDetailTest {

    // 2026-12-09T17:30:00Z is 2026-12-10T00:30:00+07:00 in Asia/Ho_Chi_Minh.
    private static final Instant NOW_VIETNAM_AFTER_MIDNIGHT = Instant.parse("2026-12-09T17:30:00Z");
    private static final UUID USER_ID = UUID.fromString("11000000-0000-0000-0000-000000000001");
    private static final UUID TOPIC_ID = UUID.fromString("11000000-0000-0000-0000-000000000010");
    private static final UUID DEPT_IT = UUID.fromString("11000000-0000-0000-0000-000000000020");
    private static final UUID ASSIGNEE_ID = UUID.fromString("11000000-0000-0000-0000-000000000030");
    private static final UUID CLOSER_ID = UUID.fromString("11000000-0000-0000-0000-000000000031");
    private static final UUID LINK_ID = UUID.fromString("11000000-0000-0000-0000-000000000040");
    private static final UUID PREV_LINK_ID = UUID.fromString("11000000-0000-0000-0000-000000000041");

    private KnowledgeGapTopicRepository topics;
    private KnowledgeGapSignalRepository signals;
    private ProjectMembershipLookup membershipLookup;
    private GapDepartmentNames departmentNamesPort;
    private GapWorkspaceZone workspaceZonePort;
    private AccountDirectory accountDirectory;
    private UserListService userListService;
    private KnowledgeGapMapper mapper;
    private GapScopeResolver scopeResolver;

    @BeforeEach
    void setUp() {
        topics = mock(KnowledgeGapTopicRepository.class);
        signals = mock(KnowledgeGapSignalRepository.class);
        membershipLookup = mock(ProjectMembershipLookup.class);
        departmentNamesPort = mock(GapDepartmentNames.class);
        workspaceZonePort = null;
        accountDirectory = mock(AccountDirectory.class);
        userListService = mock(UserListService.class);
        mapper = Mappers.getMapper(KnowledgeGapMapper.class);
        scopeResolver = new GapScopeResolver(membershipLookup);
    }

    @Test
    void returnsOpenTopicDetailWithFiveNewestExamplesAndIssueKeyOnlyForIssueKind_AC_003_5() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(USER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_IT, "IT Support", ProjectRole.PROJECT_MANAGER)));

        Instant createdAt = Instant.parse("2026-11-01T08:00:00Z");
        Instant lastSignalAt = Instant.parse("2026-12-09T10:00:00Z");
        KnowledgeGapTopic topic = topic(
                TOPIC_ID,
                DEPT_IT,
                "VPN handshake failure",
                GapStatus.OPEN,
                8,
                lastSignalAt,
                ASSIGNEE_ID,
                LocalDate.of(2026, 12, 15),
                createdAt,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        when(topics.findVisibleById(
                        eq(TOPIC_ID),
                        eq(false),
                        eq(USER_ID),
                        eq(true),
                        eq(Set.of(DEPT_IT)),
                        eq(NOW_VIETNAM_AFTER_MIDNIGHT.minus(Duration.ofDays(30)))))
                .thenReturn(Optional.of(KnowledgeGapTopicRepository.TopicRow.of(topic, 5)));

        Instant t5 = Instant.parse("2026-12-09T10:00:00Z");
        Instant t4 = Instant.parse("2026-12-08T10:00:00Z");
        Instant t3 = Instant.parse("2026-12-07T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-06T10:00:00Z");
        Instant t1 = Instant.parse("2026-12-05T10:00:00Z");
        when(signals.findTop5ByTopicIdOrderByOccurredAtDescIdDesc(TOPIC_ID))
                .thenReturn(List.of(
                        signal(GapSignalKind.ISSUE, "SUP-105", "VPN drops on macOS 15", t5),
                        signal(GapSignalKind.CHATBOT_WEB, UUID.randomUUID().toString(), "How to fix VPN timeout?", t4),
                        signal(
                                GapSignalKind.CHATBOT_JIRA_APP,
                                UUID.randomUUID().toString(),
                                "VPN certificate error",
                                t3),
                        signal(GapSignalKind.ISSUE, "SUP-102", "Cannot connect VPN remotely", t2),
                        signal(GapSignalKind.CHATBOT_WEB, UUID.randomUUID().toString(), "VPN client stuck", t1)));

        when(departmentNamesPort.names(Set.of(DEPT_IT))).thenReturn(Map.of(DEPT_IT, "IT Support"));
        when(accountDirectory.findByIds(Set.of(ASSIGNEE_ID)))
                .thenReturn(Map.of(
                        ASSIGNEE_ID, new DirectoryAccount(ASSIGNEE_ID, "alice@example.test", "Alice Nguyen", true)));

        KnowledgeGapDetailResponse detail = service(NOW_VIETNAM_AFTER_MIDNIGHT).detail(pm, TOPIC_ID.toString());

        assertThat(detail)
                .isEqualTo(new KnowledgeGapDetailResponse(
                        TOPIC_ID,
                        "VPN handshake failure",
                        new GapDepartmentResponse(DEPT_IT, "IT Support"),
                        GapStatus.OPEN,
                        false,
                        8,
                        5,
                        lastSignalAt,
                        new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                        LocalDate.of(2026, 12, 15),
                        false,
                        createdAt,
                        List.of(
                                new KnowledgeGapExampleResponse(
                                        "VPN drops on macOS 15", GapSignalKind.ISSUE, t5, "SUP-105"),
                                new KnowledgeGapExampleResponse(
                                        "How to fix VPN timeout?", GapSignalKind.CHATBOT_WEB, t4, null),
                                new KnowledgeGapExampleResponse(
                                        "VPN certificate error", GapSignalKind.CHATBOT_JIRA_APP, t3, null),
                                new KnowledgeGapExampleResponse(
                                        "Cannot connect VPN remotely", GapSignalKind.ISSUE, t2, "SUP-102"),
                                new KnowledgeGapExampleResponse(
                                        "VPN client stuck", GapSignalKind.CHATBOT_WEB, t1, null)),
                        null,
                        null,
                        null,
                        null,
                        null));
        verify(accountDirectory, times(1)).findByIds(Set.of(ASSIGNEE_ID));
        verify(accountDirectory, never()).findById(any());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("detailScenarios")
    void returnsClosedReopenedAndFallbackNamedTopicDetailInOneAccountBatch_AC_003_5(
            String label,
            KnowledgeGapTopic topic,
            Map<UUID, DirectoryAccount> accounts,
            KnowledgeGapDetailResponse expected) {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());
        when(topics.findVisibleById(eq(TOPIC_ID), eq(true), eq(USER_ID), eq(false), anySet(), any()))
                .thenReturn(Optional.of(KnowledgeGapTopicRepository.TopicRow.of(topic, 2)));
        when(signals.findTop5ByTopicIdOrderByOccurredAtDescIdDesc(TOPIC_ID)).thenReturn(List.of());
        when(departmentNamesPort.names(Set.of(DEPT_IT))).thenReturn(Map.of(DEPT_IT, "IT"));
        Set<UUID> personIds = new HashSet<>();
        if (topic.getAssigneeId() != null) {
            personIds.add(topic.getAssigneeId());
        }
        if (topic.getClosedBy() != null) {
            personIds.add(topic.getClosedBy());
        }
        when(accountDirectory.findByIds(personIds)).thenReturn(accounts);

        KnowledgeGapDetailResponse detail = service(NOW_VIETNAM_AFTER_MIDNIGHT).detail(km, TOPIC_ID.toString());

        assertThat(detail).isEqualTo(expected);
        if (personIds.isEmpty()) {
            verifyNoInteractions(accountDirectory);
        } else {
            verify(accountDirectory, times(1)).findByIds(personIds);
            verify(accountDirectory, never()).findById(any());
        }
        if (topic.getDepartmentId() == null) {
            verifyNoInteractions(departmentNamesPort);
        }
    }

    @Test
    void computesOverdueInWorkspaceTimeZoneOnDetail_AC_003_5_AC_003_6() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());

        KnowledgeGapTopic topic = topic(
                TOPIC_ID,
                null,
                "Due yesterday in Vietnam",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                LocalDate.of(2026, 12, 9),
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        when(topics.findVisibleById(eq(TOPIC_ID), eq(true), eq(USER_ID), eq(false), anySet(), any()))
                .thenReturn(Optional.of(KnowledgeGapTopicRepository.TopicRow.of(topic, 1)));
        when(signals.findTop5ByTopicIdOrderByOccurredAtDescIdDesc(TOPIC_ID)).thenReturn(List.of());

        // Default Asia/Ho_Chi_Minh: local date is 2026-12-10 -> dueDate 2026-12-09 is overdue.
        assertThat(service(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .detail(km, TOPIC_ID.toString())
                        .overdue())
                .isTrue();

        // UTC: local date is 2026-12-09 -> dueDate 2026-12-09 is NOT overdue.
        workspaceZonePort = () -> ZoneId.of("UTC");
        assertThat(service(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .detail(km, TOPIC_ID.toString())
                        .overdue())
                .isFalse();
    }

    @Test
    void fallsBackToManagedDepartmentNameWhenDepartmentPortOmitsId_AC_003_5() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(USER_ID))
                .thenReturn(List.of(new ProjectMembership(
                        UUID.randomUUID(), "SUP", DEPT_IT, "Archived IT", ProjectRole.PROJECT_MANAGER)));
        KnowledgeGapTopic topic = topic(
                TOPIC_ID,
                DEPT_IT,
                "Legacy tool access",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        when(topics.findVisibleById(eq(TOPIC_ID), eq(false), eq(USER_ID), eq(true), eq(Set.of(DEPT_IT)), any()))
                .thenReturn(Optional.of(KnowledgeGapTopicRepository.TopicRow.of(topic, 1)));
        when(signals.findTop5ByTopicIdOrderByOccurredAtDescIdDesc(TOPIC_ID)).thenReturn(List.of());
        when(departmentNamesPort.names(Set.of(DEPT_IT))).thenReturn(Map.of());

        KnowledgeGapDetailResponse detail = service(NOW_VIETNAM_AFTER_MIDNIGHT).detail(pm, TOPIC_ID.toString());

        assertThat(detail.department()).isEqualTo(new GapDepartmentResponse(DEPT_IT, "Archived IT"));

        // Neither the port nor the memberships know the department: the name is empty, not missing.
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());
        KnowledgeGapTopic unnamed = topic(
                TOPIC_ID,
                DEPT_IT,
                "Legacy tool access",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        when(topics.findVisibleById(eq(TOPIC_ID), eq(true), eq(USER_ID), eq(false), anySet(), any()))
                .thenReturn(Optional.of(KnowledgeGapTopicRepository.TopicRow.of(unnamed, 1)));

        assertThat(service(NOW_VIETNAM_AFTER_MIDNIGHT)
                        .detail(user(Role.KNOWLEDGE_MANAGER), TOPIC_ID.toString())
                        .department())
                .isEqualTo(new GapDepartmentResponse(DEPT_IT, ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("gapIdsThatAreNotFound")
    void throwsNotFoundMsg04ForNonUuidUnknownOrOutOfScopeGapId_Edge14_AC_003_9(String label, String rawId) {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());
        when(topics.findVisibleById(eq(TOPIC_ID), eq(false), eq(USER_ID), eq(false), anySet(), any()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service(NOW_VIETNAM_AFTER_MIDNIGHT).detail(pm, rawId))
                .isInstanceOf(KnowledgeGapNotFoundException.class)
                .satisfies(error -> {
                    KnowledgeGapNotFoundException notFound = (KnowledgeGapNotFoundException) error;
                    assertThat(notFound.getCode()).isEqualTo("MSG04");
                    assertThat(notFound.getParams()).isEmpty();
                });

        verifyNoInteractions(signals, accountDirectory);
        if (!TOPIC_ID.toString().equals(rawId)) {
            verifyNoInteractions(topics, membershipLookup);
        }
    }

    @Test
    void exposesNoAskerOrReporterComponentsOnResponseDtos_Edge17_AC_003_11() {
        List<Class<?>> dtoTypes = List.of(
                KnowledgeGapResponse.class,
                KnowledgeGapDetailResponse.class,
                KnowledgeGapExampleResponse.class,
                KnowledgeGapLinkResponse.class);
        for (Class<?> dtoType : dtoTypes) {
            for (RecordComponent component : dtoType.getRecordComponents()) {
                String lower = component.getName().toLowerCase();
                assertThat(lower)
                        .as("Field %s on %s", component.getName(), dtoType.getSimpleName())
                        .doesNotContain("asker")
                        .doesNotContain("reporter")
                        .doesNotContain("userid")
                        .doesNotContain("email")
                        .doesNotContain("author")
                        .doesNotContain("sourceref");
            }
        }
    }

    private static Stream<Arguments> detailScenarios() {
        Instant createdAt = Instant.parse("2026-11-10T08:00:00Z");
        Instant lastSignalAt = Instant.parse("2026-12-08T08:00:00Z");
        Instant closedAt = Instant.parse("2026-12-09T09:00:00Z");
        Instant reopenedAt = Instant.parse("2026-12-09T11:05:00Z");
        LocalDate dueDate = LocalDate.of(2026, 12, 1);
        DirectoryAccount alice = new DirectoryAccount(ASSIGNEE_ID, "alice@example.test", "Alice Nguyen", true);
        KnowledgeGapLinkResponse solution =
                new KnowledgeGapLinkResponse(GapLinkType.SOLUTION, LINK_ID, "Clear SSO session cookies");
        return Stream.of(
                Arguments.of(
                        "closed topic: closer falls back to email, Solution link",
                        topic(
                                TOPIC_ID,
                                DEPT_IT,
                                "SSO login loop",
                                GapStatus.CLOSED,
                                4,
                                lastSignalAt,
                                ASSIGNEE_ID,
                                dueDate,
                                createdAt,
                                closedAt,
                                CLOSER_ID,
                                GapLinkType.SOLUTION,
                                LINK_ID,
                                "Clear SSO session cookies",
                                null,
                                null,
                                null,
                                null),
                        Map.of(
                                ASSIGNEE_ID,
                                alice,
                                CLOSER_ID,
                                new DirectoryAccount(CLOSER_ID, "closer@example.test", "   ", true)),
                        new KnowledgeGapDetailResponse(
                                TOPIC_ID,
                                "SSO login loop",
                                new GapDepartmentResponse(DEPT_IT, "IT"),
                                GapStatus.CLOSED,
                                false,
                                4,
                                2,
                                lastSignalAt,
                                new GapPersonResponse(ASSIGNEE_ID, "Alice Nguyen"),
                                dueDate,
                                false,
                                createdAt,
                                List.of(),
                                closedAt,
                                "closer@example.test",
                                solution,
                                null,
                                null)),
                Arguments.of(
                        "reopened No Department topic with a previous Wiki link",
                        topic(
                                TOPIC_ID,
                                null,
                                "Printer queue stuck",
                                GapStatus.OPEN,
                                6,
                                lastSignalAt,
                                null,
                                null,
                                createdAt,
                                null,
                                null,
                                null,
                                null,
                                null,
                                reopenedAt,
                                GapLinkType.WIKI_PAGE,
                                PREV_LINK_ID,
                                "Office Printer Handbook"),
                        Map.of(),
                        new KnowledgeGapDetailResponse(
                                TOPIC_ID,
                                "Printer queue stuck",
                                null,
                                GapStatus.OPEN,
                                true,
                                6,
                                2,
                                lastSignalAt,
                                null,
                                null,
                                false,
                                createdAt,
                                List.of(),
                                null,
                                null,
                                null,
                                reopenedAt,
                                new KnowledgeGapLinkResponse(
                                        GapLinkType.WIKI_PAGE, PREV_LINK_ID, "Office Printer Handbook"))),
                Arguments.of(
                        "unknown people and half-filled links get empty names and no link",
                        topic(
                                TOPIC_ID,
                                null,
                                "Orphaned links",
                                GapStatus.CLOSED,
                                4,
                                lastSignalAt,
                                ASSIGNEE_ID,
                                null,
                                createdAt,
                                closedAt,
                                CLOSER_ID,
                                GapLinkType.SOLUTION,
                                null,
                                "Link without id",
                                null,
                                GapLinkType.WIKI_PAGE,
                                PREV_LINK_ID,
                                null),
                        Map.of(),
                        new KnowledgeGapDetailResponse(
                                TOPIC_ID,
                                "Orphaned links",
                                null,
                                GapStatus.CLOSED,
                                false,
                                4,
                                2,
                                lastSignalAt,
                                new GapPersonResponse(ASSIGNEE_ID, ""),
                                null,
                                false,
                                createdAt,
                                List.of(),
                                closedAt,
                                "",
                                null,
                                null,
                                new KnowledgeGapLinkResponse(GapLinkType.WIKI_PAGE, PREV_LINK_ID, ""))),
                Arguments.of(
                        "people without a usable name or email",
                        topic(
                                TOPIC_ID,
                                null,
                                "Nameless people",
                                GapStatus.CLOSED,
                                4,
                                lastSignalAt,
                                ASSIGNEE_ID,
                                null,
                                createdAt,
                                closedAt,
                                CLOSER_ID,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null),
                        Map.of(
                                ASSIGNEE_ID,
                                new DirectoryAccount(ASSIGNEE_ID, "assignee@example.test", null, true),
                                CLOSER_ID,
                                new DirectoryAccount(CLOSER_ID, null, "  ", true)),
                        new KnowledgeGapDetailResponse(
                                TOPIC_ID,
                                "Nameless people",
                                null,
                                GapStatus.CLOSED,
                                false,
                                4,
                                2,
                                lastSignalAt,
                                new GapPersonResponse(ASSIGNEE_ID, "assignee@example.test"),
                                null,
                                false,
                                createdAt,
                                List.of(),
                                closedAt,
                                "",
                                null,
                                null,
                                null)));
    }

    private static Stream<Arguments> gapIdsThatAreNotFound() {
        return Stream.of(
                Arguments.of("unknown or out-of-scope topic", TOPIC_ID.toString()),
                Arguments.of("no id", null),
                Arguments.of("not a UUID", "abc"),
                Arguments.of("malformed UUID", "1-1-1-1-1"),
                Arguments.of("empty id", ""),
                Arguments.of("blank id", "   "),
                Arguments.of("text", "not-a-uuid"));
    }

    private KnowledgeGapQueryServiceImpl service(Instant now) {
        GapPorts ports = new GapPorts(
                provider(KnowledgeGapAssignees.class, null),
                provider(GapSolutionLinks.class, null),
                provider(GapWikiLinks.class, null),
                provider(GapWorkspaceZone.class, workspaceZonePort),
                provider(GapDepartmentNames.class, departmentNamesPort),
                userListService);
        return new KnowledgeGapQueryServiceImpl(
                topics,
                signals,
                scopeResolver,
                ports,
                accountDirectory,
                userListService,
                mapper,
                provider(Clock.class, Clock.fixed(now, ZoneOffset.UTC)));
    }

    private static TSolveUser user(Role... roles) {
        return new TSolveUser(USER_ID, "user@example.test", "Test User", Set.of(roles));
    }

    private static KnowledgeGapSignal signal(GapSignalKind kind, String sourceRef, String text, Instant occurredAt) {
        KnowledgeGapSignal signal = BeanUtils.instantiateClass(KnowledgeGapSignal.class);
        ReflectionTestUtils.setField(signal, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(signal, "kind", kind);
        ReflectionTestUtils.setField(signal, "sourceRef", sourceRef);
        ReflectionTestUtils.setField(signal, "text", text);
        ReflectionTestUtils.setField(signal, "occurredAt", occurredAt);
        ReflectionTestUtils.setField(signal, "receivedAt", occurredAt);
        ReflectionTestUtils.setField(signal, "topicId", TOPIC_ID);
        return signal;
    }

    private static KnowledgeGapTopic topic(
            UUID id,
            UUID departmentId,
            String title,
            GapStatus status,
            int signalCount,
            Instant lastSignalAt,
            UUID assigneeId,
            LocalDate dueDate,
            Instant createdAt,
            Instant closedAt,
            UUID closedBy,
            GapLinkType linkType,
            UUID linkId,
            String linkTitle,
            Instant reopenedAt,
            GapLinkType previousLinkType,
            UUID previousLinkId,
            String previousLinkTitle) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", status);
        ReflectionTestUtils.setField(topic, "signalCount", signalCount);
        ReflectionTestUtils.setField(topic, "lastSignalAt", lastSignalAt);
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "createdAt", createdAt);
        ReflectionTestUtils.setField(topic, "closedAt", closedAt);
        ReflectionTestUtils.setField(topic, "closedBy", closedBy);
        ReflectionTestUtils.setField(topic, "linkType", linkType);
        ReflectionTestUtils.setField(topic, "linkId", linkId);
        ReflectionTestUtils.setField(topic, "linkTitle", linkTitle);
        ReflectionTestUtils.setField(topic, "reopenedAt", reopenedAt);
        ReflectionTestUtils.setField(topic, "previousLinkType", previousLinkType);
        ReflectionTestUtils.setField(topic, "previousLinkId", previousLinkId);
        ReflectionTestUtils.setField(topic, "previousLinkTitle", previousLinkTitle);
        return topic;
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
