package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectMembership;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.common.session.lookup.ProjectMembershipLookup;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.service.UserListService;
import vn.tsolve.knowledgegap.dto.GapDepartmentResponse;
import vn.tsolve.knowledgegap.dto.GapListQuery;
import vn.tsolve.knowledgegap.dto.GapPersonResponse;
import vn.tsolve.knowledgegap.dto.GapScope;
import vn.tsolve.knowledgegap.dto.KnowledgeGapResponse;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.mapper.KnowledgeGapMapper;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapDepartmentNames;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.GapWorkspaceZone;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;

class KnowledgeGapQueryServiceImplTest {

    // 2026-12-09T17:30:00Z is 2026-12-10T00:30:00+07:00 in Asia/Ho_Chi_Minh (next calendar day in Vietnam).
    private static final Instant NOW_VIETNAM_AFTER_MIDNIGHT = Instant.parse("2026-12-09T17:30:00Z");
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID DEPT_IT = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID DEPT_HR = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID DEPT_FIN = UUID.fromString("20000000-0000-0000-0000-000000000003");
    private static final UUID DEPT_MANAGED = UUID.fromString("20000000-0000-0000-0000-000000000004");
    private static final UUID ASSIGNEE_1 = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID ASSIGNEE_2 = UUID.fromString("30000000-0000-0000-0000-000000000002");
    private static final UUID ASSIGNEE_3 = UUID.fromString("30000000-0000-0000-0000-000000000003");
    private static final UUID ASSIGNEE_4 = UUID.fromString("30000000-0000-0000-0000-000000000004");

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
    void mapsTopicFieldsAndResolvesNamesInOneBatchCallPerPage_AC_003_1() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());

        UUID topic1Id = UUID.randomUUID();
        UUID topic2Id = UUID.randomUUID();
        UUID topic3Id = UUID.randomUUID();
        UUID topic4Id = UUID.randomUUID();
        UUID topic5Id = UUID.randomUUID();
        Instant last1 = Instant.parse("2026-12-09T10:00:00Z");
        Instant last2 = Instant.parse("2026-12-08T10:00:00Z");
        Instant last3 = Instant.parse("2026-12-07T10:00:00Z");
        Instant reopenedAt = Instant.parse("2026-12-09T09:00:00Z");

        KnowledgeGapTopic topic1 = topic(
                topic1Id,
                DEPT_IT,
                "VPN timeout",
                GapStatus.OPEN,
                7,
                last1,
                ASSIGNEE_1,
                LocalDate.of(2026, 12, 12),
                reopenedAt);
        KnowledgeGapTopic topic2 =
                topic(topic2Id, DEPT_IT, "Email quota", GapStatus.OPEN, 3, last2, ASSIGNEE_1, null, null);
        KnowledgeGapTopic topic3 = topic(
                topic3Id, null, "General FAQ", GapStatus.CLOSED, 5, last3, ASSIGNEE_2, LocalDate.of(2026, 12, 1), null);
        KnowledgeGapTopic topic4 =
                topic(topic4Id, DEPT_HR, "Unknown people", GapStatus.OPEN, 2, last3, ASSIGNEE_3, null, null);
        KnowledgeGapTopic topic5 = topic(topic5Id, null, "Nameless", GapStatus.OPEN, 1, last3, ASSIGNEE_4, null, null);

        when(topics.findVisiblePage(
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anySet(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyBoolean(),
                        anyBoolean(),
                        any(),
                        any(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(
                        List.of(
                                KnowledgeGapTopicRepository.TopicRow.of(topic1, 4),
                                KnowledgeGapTopicRepository.TopicRow.of(topic2, 2),
                                KnowledgeGapTopicRepository.TopicRow.of(topic3, 0),
                                KnowledgeGapTopicRepository.TopicRow.of(topic4, 1),
                                KnowledgeGapTopicRepository.TopicRow.of(topic5, 1)),
                        PageRequest.of(0, 20),
                        5));
        when(departmentNamesPort.names(Set.of(DEPT_IT, DEPT_HR))).thenReturn(Map.of(DEPT_IT, "IT Support"));
        DirectoryAccount alice = new DirectoryAccount(ASSIGNEE_1, "alice@example.test", "Alice Nguyen", true);
        DirectoryAccount bob = new DirectoryAccount(ASSIGNEE_2, "bob@example.test", "   ", false);
        DirectoryAccount nameless = new DirectoryAccount(ASSIGNEE_4, null, null, true);
        when(accountDirectory.findByIds(Set.of(ASSIGNEE_1, ASSIGNEE_2, ASSIGNEE_3, ASSIGNEE_4)))
                .thenReturn(Map.of(ASSIGNEE_1, alice, ASSIGNEE_2, bob, ASSIGNEE_4, nameless));

        Page<KnowledgeGapResponse> page =
                service(NOW_VIETNAM_AFTER_MIDNIGHT).list(km, GapListQuery.parse(null, null, null, null, null));

        assertThat(page.getTotalElements()).isEqualTo(5);
        assertThat(page.getContent())
                .containsExactly(
                        new KnowledgeGapResponse(
                                topic1Id,
                                "VPN timeout",
                                new GapDepartmentResponse(DEPT_IT, "IT Support"),
                                GapStatus.OPEN,
                                true,
                                7,
                                4,
                                last1,
                                new GapPersonResponse(ASSIGNEE_1, "Alice Nguyen"),
                                LocalDate.of(2026, 12, 12),
                                false),
                        new KnowledgeGapResponse(
                                topic2Id,
                                "Email quota",
                                new GapDepartmentResponse(DEPT_IT, "IT Support"),
                                GapStatus.OPEN,
                                false,
                                3,
                                2,
                                last2,
                                new GapPersonResponse(ASSIGNEE_1, "Alice Nguyen"),
                                null,
                                false),
                        new KnowledgeGapResponse(
                                topic3Id,
                                "General FAQ",
                                null,
                                GapStatus.CLOSED,
                                false,
                                5,
                                0,
                                last3,
                                new GapPersonResponse(ASSIGNEE_2, "bob@example.test"),
                                LocalDate.of(2026, 12, 1),
                                false),
                        new KnowledgeGapResponse(
                                topic4Id,
                                "Unknown people",
                                new GapDepartmentResponse(DEPT_HR, ""),
                                GapStatus.OPEN,
                                false,
                                2,
                                1,
                                last3,
                                new GapPersonResponse(ASSIGNEE_3, ""),
                                null,
                                false),
                        new KnowledgeGapResponse(
                                topic5Id,
                                "Nameless",
                                null,
                                GapStatus.OPEN,
                                false,
                                1,
                                1,
                                last3,
                                new GapPersonResponse(ASSIGNEE_4, ""),
                                null,
                                false));

        verify(departmentNamesPort, times(1)).names(Set.of(DEPT_IT, DEPT_HR));
        verify(accountDirectory, times(1)).findByIds(Set.of(ASSIGNEE_1, ASSIGNEE_2, ASSIGNEE_3, ASSIGNEE_4));
        verify(accountDirectory, never()).findById(any());
    }

    @Test
    void combinesStatusAssignedToMeAndDepartmentFiltersWithAndAndCapsPageSizeAt100_AC_003_3_AC_003_4() {
        TSolveUser pm = user(Role.PROJECT_MANAGER);
        when(membershipLookup.findProjects(USER_ID))
                .thenReturn(List.of(
                        new ProjectMembership(UUID.randomUUID(), "SUP", DEPT_IT, "IT", ProjectRole.PROJECT_MANAGER),
                        new ProjectMembership(UUID.randomUUID(), "HRD", DEPT_HR, "HR", ProjectRole.MEMBER)));
        when(topics.findVisiblePage(
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anySet(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyBoolean(),
                        anyBoolean(),
                        any(),
                        any(),
                        any(Pageable.class)))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));

        KnowledgeGapQueryServiceImpl svc = service(NOW_VIETNAM_AFTER_MIDNIGHT);

        // Default status=OPEN, assignedToMe=false, no department filter
        svc.list(pm, GapListQuery.parse(null, null, null, null, null));
        verify(topics)
                .findVisiblePage(
                        eq(false),
                        eq(USER_ID),
                        eq(true),
                        eq(Set.of(DEPT_IT)),
                        eq(true),
                        eq(GapStatus.OPEN),
                        eq(false),
                        eq(false),
                        eq(false),
                        any(),
                        eq(NOW_VIETNAM_AFTER_MIDNIGHT.minus(Duration.ofDays(30))),
                        eq(PageRequest.of(0, 20)));

        // CLOSED + assignedToMe=true + departmentId=none
        svc.list(pm, GapListQuery.parse("CLOSED", "true", "none", 1, 50));
        verify(topics)
                .findVisiblePage(
                        eq(false),
                        eq(USER_ID),
                        eq(true),
                        eq(Set.of(DEPT_IT)),
                        eq(true),
                        eq(GapStatus.CLOSED),
                        eq(true),
                        eq(true),
                        eq(false),
                        any(),
                        eq(NOW_VIETNAM_AFTER_MIDNIGHT.minus(Duration.ofDays(30))),
                        eq(PageRequest.of(1, 50)));

        // ALL + departmentId=<uuid> + size above 100 capped to 100
        svc.list(pm, GapListQuery.parse("ALL", "false", DEPT_HR.toString(), 0, 500));
        verify(topics)
                .findVisiblePage(
                        eq(false),
                        eq(USER_ID),
                        eq(true),
                        eq(Set.of(DEPT_IT)),
                        eq(false),
                        eq(GapStatus.OPEN),
                        eq(false),
                        eq(false),
                        eq(true),
                        eq(DEPT_HR),
                        eq(NOW_VIETNAM_AFTER_MIDNIGHT.minus(Duration.ofDays(30))),
                        eq(PageRequest.of(0, 100)));
    }

    @Test
    void computesOverdueInWorkspaceTimeZoneAcrossUtcDayBoundary_Edge18_AC_003_6() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());

        // At 2026-12-09T17:30:00Z, Vietnam local date is 2026-12-10 while UTC date is still 2026-12-09.
        KnowledgeGapTopic dueTodayVietnam = topic(
                UUID.randomUUID(),
                null,
                "Due today VN",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                LocalDate.of(2026, 12, 10),
                null);
        KnowledgeGapTopic dueYesterdayVietnam = topic(
                UUID.randomUUID(),
                null,
                "Due yesterday VN",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                LocalDate.of(2026, 12, 9),
                null);
        KnowledgeGapTopic closedPastDue = topic(
                UUID.randomUUID(),
                null,
                "Closed past due",
                GapStatus.CLOSED,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                LocalDate.of(2026, 12, 1),
                null);
        KnowledgeGapTopic openNoDueDate = topic(
                UUID.randomUUID(),
                null,
                "No due date",
                GapStatus.OPEN,
                1,
                NOW_VIETNAM_AFTER_MIDNIGHT,
                null,
                null,
                null);

        when(topics.findVisiblePage(
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anySet(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyBoolean(),
                        anyBoolean(),
                        any(),
                        any(),
                        any(Pageable.class)))
                .thenReturn(new PageImpl<>(
                        List.of(
                                KnowledgeGapTopicRepository.TopicRow.of(dueTodayVietnam, 1),
                                KnowledgeGapTopicRepository.TopicRow.of(dueYesterdayVietnam, 1),
                                KnowledgeGapTopicRepository.TopicRow.of(closedPastDue, 1),
                                KnowledgeGapTopicRepository.TopicRow.of(openNoDueDate, 1)),
                        PageRequest.of(0, 20),
                        4));

        // Default stand-in zone Asia/Ho_Chi_Minh: today = 2026-12-10.
        List<KnowledgeGapResponse> vietnam = service(NOW_VIETNAM_AFTER_MIDNIGHT)
                .list(km, GapListQuery.parse("ALL", null, null, null, null))
                .getContent();
        assertThat(vietnam.get(0).overdue()).isFalse();
        assertThat(vietnam.get(1).overdue()).isTrue();
        assertThat(vietnam.get(2).overdue()).isFalse();
        assertThat(vietnam.get(3).overdue()).isFalse();

        // With a UTC workspace zone, today = 2026-12-09 so dueYesterdayVietnam (2026-12-09) is NOT overdue.
        workspaceZonePort = () -> ZoneId.of("UTC");
        List<KnowledgeGapResponse> utc = service(NOW_VIETNAM_AFTER_MIDNIGHT)
                .list(km, GapListQuery.parse("ALL", null, null, null, null))
                .getContent();
        assertThat(utc.get(0).overdue()).isFalse();
        assertThat(utc.get(1).overdue()).isFalse();
        assertThat(utc.get(2).overdue()).isFalse();
        assertThat(utc.get(3).overdue()).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("departmentScenarios")
    void returnsFilterDepartmentsByRoleWithNoDepartmentOnlyForKnowledgeManager_AC_003_7(
            String label,
            Role role,
            List<ProjectMembership> memberships,
            List<DepartmentRefResponse> activeDepartments,
            List<UUID> assignedDepartmentIds,
            Set<UUID> unresolvedDepartmentIds,
            Map<UUID, String> portNames,
            List<GapDepartmentResponse> expected) {
        when(membershipLookup.findProjects(USER_ID)).thenReturn(memberships);
        when(userListService.departments()).thenReturn(activeDepartments);
        when(topics.findDistinctDepartmentIdsByAssigneeId(USER_ID)).thenReturn(assignedDepartmentIds);
        when(departmentNamesPort.names(unresolvedDepartmentIds)).thenReturn(portNames);

        List<GapDepartmentResponse> result = service(NOW_VIETNAM_AFTER_MIDNIGHT).departments(user(role));

        assertThat(result).containsExactlyElementsOf(expected);
        if (role == Role.KNOWLEDGE_MANAGER) {
            verify(userListService).departments();
        } else {
            verifyNoInteractions(userListService);
        }
        if (unresolvedDepartmentIds.isEmpty()) {
            verifyNoInteractions(departmentNamesPort);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scopes")
    void resolvesScopeFromProjectManagerMembershipsAndRoles_AC_003_2(
            String label,
            Set<Role> roles,
            List<ProjectMembership> memberships,
            Set<UUID> expectedDepartments,
            Map<UUID, String> expectedNames) {
        when(membershipLookup.findProjects(USER_ID)).thenReturn(memberships);

        GapScope scope = scopeResolver.resolve(new TSolveUser(USER_ID, "user@example.test", "Test User", roles));

        assertThat(scope.accountId()).isEqualTo(USER_ID);
        assertThat(scope.managedDepartmentIds()).containsExactlyInAnyOrderElementsOf(expectedDepartments);
        assertThat(scope.managedDepartmentNames()).isEqualTo(expectedNames);
        assertThat(scope.knowledgeManager()).isEqualTo(roles.contains(Role.KNOWLEDGE_MANAGER));
        assertThat(scope.projectManager()).isEqualTo(roles.contains(Role.PROJECT_MANAGER));
    }

    @Test
    void appliesScopeRulesToDepartmentAssigneeAndRolesAndDefaultsMissingCollections_AC_003_2() {
        GapScope pm = new GapScope(USER_ID, Set.of(DEPT_IT), Map.of(DEPT_IT, "IT"), false, true);
        GapScope km = new GapScope(USER_ID, Set.of(), Map.of(), true, false);
        GapScope resolver = new GapScope(USER_ID, null, null, false, false);

        assertThat(pm.canSee(DEPT_IT, null)).isTrue();
        assertThat(pm.canSee(DEPT_HR, null)).isFalse();
        assertThat(pm.canSee(DEPT_HR, USER_ID)).isTrue();
        assertThat(pm.canSee(null, USER_ID)).isTrue();
        assertThat(pm.canSee(null, null)).isFalse();
        assertThat(pm.canManage(DEPT_IT)).isTrue();
        assertThat(pm.canManage(DEPT_HR)).isFalse();
        assertThat(pm.canManage(null)).isFalse();
        assertThat(pm.canClose(DEPT_HR, USER_ID)).isTrue();
        assertThat(pm.canClose(DEPT_IT, UUID.randomUUID())).isTrue();
        assertThat(km.canSee(DEPT_HR, null)).isTrue();
        assertThat(km.canManage(null)).isTrue();
        assertThat(resolver.managedDepartmentIds()).isEmpty();
        assertThat(resolver.managedDepartmentNames()).isEmpty();
        assertThat(resolver.canManage(DEPT_IT)).isFalse();
        assertThat(resolver.canClose(DEPT_IT, UUID.randomUUID())).isFalse();
        assertThatThrownBy(() -> new GapScope(null, Set.of(), Map.of(), false, false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void returnsEmptyPageWithTotalWhenOffsetExceedsJpaIntLimit_AC_003_4() {
        TSolveUser km = user(Role.KNOWLEDGE_MANAGER);
        when(membershipLookup.findProjects(USER_ID)).thenReturn(List.of());
        when(topics.countVisible(
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anySet(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyBoolean(),
                        anyBoolean(),
                        any()))
                .thenReturn(42L);

        Page<KnowledgeGapResponse> page = service(NOW_VIETNAM_AFTER_MIDNIGHT)
                .list(km, GapListQuery.parse(null, null, null, Integer.MAX_VALUE, 100));

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(42L);
        assertThat(page.getNumber()).isEqualTo(Integer.MAX_VALUE);
        assertThat(page.getSize()).isEqualTo(100);
        verify(topics)
                .countVisible(
                        eq(true),
                        eq(USER_ID),
                        eq(false),
                        anySet(),
                        eq(true),
                        eq(GapStatus.OPEN),
                        eq(false),
                        eq(false),
                        eq(false),
                        any());
    }

    @ParameterizedTest
    @MethodSource("invalidParseArguments")
    void rejectsInvalidListQueryParametersWithMsg06_AC_003_10(
            String status, String assignedToMe, String departmentId, Integer page, Integer size) {
        assertThatThrownBy(() -> GapListQuery.parse(status, assignedToMe, departmentId, page, size))
                .isInstanceOf(MessageCodeException.class)
                .satisfies(error -> {
                    MessageCodeException coded = (MessageCodeException) error;
                    assertThat(coded.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(coded.getCode()).isEqualTo("MSG06");
                    assertThat(coded.getField()).isNull();
                });
    }

    @Test
    void rejectsInconsistentListQueryComponentsAndMapsStatusFilters_AC_003_3_AC_003_10() {
        GapListQuery.StatusFilter open = GapListQuery.StatusFilter.OPEN;
        for (Runnable invalid : List.<Runnable>of(
                () -> new GapListQuery(open, false, DEPT_IT, true, 0, 20),
                () -> new GapListQuery(open, false, null, false, -1, 20),
                () -> new GapListQuery(open, false, null, false, 0, 0))) {
            assertThatThrownBy(invalid::run)
                    .isInstanceOf(MessageCodeException.class)
                    .satisfies(error ->
                            assertThat(((MessageCodeException) error).getCode()).isEqualTo("MSG06"));
        }
        assertThatThrownBy(() -> new GapListQuery(null, false, null, false, 0, 20))
                .isInstanceOf(NullPointerException.class);

        assertThat(new GapListQuery(open, false, null, false, 0, 500).size()).isEqualTo(100);
        assertThat(open.toGapStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(GapListQuery.StatusFilter.CLOSED.toGapStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(GapListQuery.StatusFilter.ALL.toGapStatus()).isNull();
        assertThat(GapListQuery.parse("OPEN", "true", DEPT_IT.toString().toUpperCase(), 0, 20))
                .isEqualTo(new GapListQuery(open, true, DEPT_IT, false, 0, 20));
    }

    private static Stream<Arguments> departmentScenarios() {
        List<ProjectMembership> none = List.of();
        return Stream.of(
                Arguments.of(
                        "knowledge manager: every active department plus No Department",
                        Role.KNOWLEDGE_MANAGER,
                        none,
                        Arrays.asList(
                                new DepartmentRefResponse(DEPT_IT, "Support"),
                                new DepartmentRefResponse(DEPT_HR, "human resources"),
                                new DepartmentRefResponse(null, "Ghost"),
                                new DepartmentRefResponse(DEPT_MANAGED, null)),
                        Arrays.asList(DEPT_FIN, null, DEPT_IT),
                        Set.of(DEPT_FIN),
                        Map.of(DEPT_FIN, "Finance (Archived)"),
                        List.of(
                                new GapDepartmentResponse(DEPT_FIN, "Finance (Archived)"),
                                new GapDepartmentResponse(DEPT_HR, "human resources"),
                                new GapDepartmentResponse(DEPT_IT, "Support"),
                                new GapDepartmentResponse(null, "No Department"))),
                Arguments.of(
                        "project manager: managed and assigned departments named by the port, else the membership",
                        Role.PROJECT_MANAGER,
                        List.of(
                                new ProjectMembership(
                                        UUID.randomUUID(), "SUP", DEPT_IT, "Support", ProjectRole.PROJECT_MANAGER),
                                new ProjectMembership(
                                        UUID.randomUUID(),
                                        "MGD",
                                        DEPT_MANAGED,
                                        "Managed Only",
                                        ProjectRole.PROJECT_MANAGER),
                                new ProjectMembership(UUID.randomUUID(), "HRD", DEPT_HR, "HR", ProjectRole.MEMBER)),
                        List.of(),
                        List.of(DEPT_FIN, DEPT_HR),
                        Set.of(DEPT_IT, DEPT_MANAGED, DEPT_FIN, DEPT_HR),
                        Map.of(DEPT_IT, "Support", DEPT_FIN, "Finance"),
                        List.of(
                                new GapDepartmentResponse(DEPT_FIN, "Finance"),
                                new GapDepartmentResponse(DEPT_MANAGED, "Managed Only"),
                                new GapDepartmentResponse(DEPT_IT, "Support"))),
                Arguments.of(
                        "ticket resolver: only departments of assigned topics",
                        Role.TICKET_RESOLVER,
                        List.of(new ProjectMembership(
                                UUID.randomUUID(), "SUP", DEPT_IT, "Support", ProjectRole.MEMBER)),
                        List.of(),
                        List.of(DEPT_HR),
                        Set.of(DEPT_HR),
                        Map.of(DEPT_HR, "HR"),
                        List.of(new GapDepartmentResponse(DEPT_HR, "HR"))),
                Arguments.of(
                        "ticket resolver without assigned topics",
                        Role.TICKET_RESOLVER,
                        none,
                        List.of(),
                        List.of(),
                        Set.of(),
                        Map.of(),
                        List.of()));
    }

    private static Stream<Arguments> scopes() {
        return Stream.of(
                Arguments.of(
                        "project manager manages the departments of the projects it manages",
                        Set.of(Role.PROJECT_MANAGER),
                        List.of(
                                new ProjectMembership(
                                        UUID.randomUUID(), "P1", DEPT_IT, "IT", ProjectRole.PROJECT_MANAGER),
                                new ProjectMembership(UUID.randomUUID(), "P2", DEPT_HR, "HR", ProjectRole.MEMBER)),
                        Set.of(DEPT_IT),
                        Map.of(DEPT_IT, "IT")),
                Arguments.of(
                        "memberships unavailable",
                        Set.of(Role.KNOWLEDGE_MANAGER, Role.PROJECT_MANAGER),
                        null,
                        Set.of(),
                        Map.of()),
                Arguments.of(
                        "managed projects without a department or a department name",
                        Set.of(Role.TICKET_RESOLVER),
                        List.of(
                                new ProjectMembership(
                                        UUID.randomUUID(), "P1", null, "Ghost", ProjectRole.PROJECT_MANAGER),
                                new ProjectMembership(
                                        UUID.randomUUID(), "P2", DEPT_IT, null, ProjectRole.PROJECT_MANAGER)),
                        Set.of(DEPT_IT),
                        Map.of()));
    }

    private static Stream<Arguments> invalidParseArguments() {
        return Stream.of(
                Arguments.of("open", null, null, null, null),
                Arguments.of("", null, null, null, null),
                Arguments.of("INVALID", null, null, null, null),
                Arguments.of(null, "maybe", null, null, null),
                Arguments.of(null, "yes", null, null, null),
                Arguments.of(null, "1", null, null, null),
                Arguments.of(null, "", null, null, null),
                Arguments.of(null, null, "x", null, null),
                Arguments.of(null, null, "NONE", null, null),
                Arguments.of(null, null, "1-1-1-1-1", null, null),
                Arguments.of(null, null, "", null, null),
                Arguments.of(null, null, null, -1, null),
                Arguments.of(null, null, null, null, 0),
                Arguments.of(null, null, null, null, -10));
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

    private static KnowledgeGapTopic topic(
            UUID id,
            UUID departmentId,
            String title,
            GapStatus status,
            int signalCount,
            Instant lastSignalAt,
            UUID assigneeId,
            LocalDate dueDate,
            Instant reopenedAt) {
        KnowledgeGapTopic topic = BeanUtils.instantiateClass(KnowledgeGapTopic.class);
        ReflectionTestUtils.setField(topic, "id", id);
        ReflectionTestUtils.setField(topic, "departmentId", departmentId);
        ReflectionTestUtils.setField(topic, "title", title);
        ReflectionTestUtils.setField(topic, "status", status);
        ReflectionTestUtils.setField(topic, "signalCount", signalCount);
        ReflectionTestUtils.setField(topic, "lastSignalAt", lastSignalAt);
        ReflectionTestUtils.setField(topic, "assigneeId", assigneeId);
        ReflectionTestUtils.setField(topic, "dueDate", dueDate);
        ReflectionTestUtils.setField(topic, "reopenedAt", reopenedAt);
        ReflectionTestUtils.setField(topic, "createdAt", lastSignalAt);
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
