package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Coverage;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DayOutcome;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DepartmentCoverage;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DepartmentOption;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Feedback;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Freshness;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Options;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Outcomes;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectOption;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectOutcome;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.TicketFeedback;
import vn.tsolve.analytics.exception.InvalidDashboardFilterException;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.analytics.repository.DashboardRepository.Department;
import vn.tsolve.analytics.repository.DashboardRepository.OutcomeCount;
import vn.tsolve.analytics.repository.DashboardRepository.Project;
import vn.tsolve.analytics.repository.DashboardRepository.TicketStatusCount;
import vn.tsolve.analytics.service.impl.DashboardPeriod;
import vn.tsolve.analytics.service.impl.DashboardScope;
import vn.tsolve.analytics.service.impl.DashboardServiceImpl;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;

class DashboardServiceImplTest {
    private static final UUID DEPARTMENT = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final UUID PROJECT = UUID.fromString("00000000-0000-0000-0000-000000000021");
    private static final UUID PROJECT_2 = UUID.fromString("00000000-0000-0000-0000-000000000022");
    private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-000000000031");
    private static final TSolveUser ADMIN = user(Role.ADMIN);
    private static final TSolveUser PM = user(Role.PROJECT_MANAGER);
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-06T18:00:00Z"), ZoneOffset.UTC);
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final DashboardRepository repository = mock(DashboardRepository.class);
    private DashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        var beans = new StaticListableBeanFactory();
        beans.addBean("clock", CLOCK);
        when(repository.findFreshness()).thenReturn(new Freshness(null, false));
        service = serviceWith(beans);
    }

    private DashboardServiceImpl serviceWith(StaticListableBeanFactory beans) {
        return new DashboardServiceImpl(
                repository,
                beans.getBeanProvider(Clock.class),
                DashboardTestPorts.from(beans),
                new TriageProperties(0.7));
    }

    @Test
    void defaultsToThirtyVietnamDays_AC_004_2() {
        var result = service.dashboard(ADMIN, null, null, null, null);
        assertThat(result.period().from()).isEqualTo(LocalDate.of(2026, 10, 9));
        assertThat(result.period().to()).isEqualTo(LocalDate.of(2026, 11, 7));
        assertThat(result.outcomes().perDay()).hasSize(30);
        assertThat(result.outcomes().perDay())
                .extracting(DayOutcome::date)
                .containsExactlyElementsOf(LocalDate.of(2026, 10, 9)
                        .datesUntil(LocalDate.of(2026, 11, 8))
                        .toList());
    }

    @Test
    void usesUtcClockWhenNoBeanExists_AC_004_2() {
        var withoutClock = serviceWith(new StaticListableBeanFactory());
        var before = LocalDate.now(Clock.system(ZONE));
        var result = withoutClock.dashboard(ADMIN, null, null, null, null);
        var after = LocalDate.now(Clock.system(ZONE));
        assertThat(result.period().to()).isBetween(before, after);
        assertThat(result.period().from()).isEqualTo(result.period().to().minusDays(29));
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "NULL,2026-11-07",
                "2026-11-07,NULL",
                "2026-02-30,2026-11-07",
                "2026-1-01,2026-11-07",
                "bad,2026-11-07",
                "2026-11-07,2026-11-06",
                "2026-11-07,2026-11-08",
                "'',2026-11-07",
                "2026-11-07T00:00:00Z,2026-11-07",
                "2026-01-01,2026-02-29",
                "2026-11-07,''",
                "2026-11-08,2026-11-08",
                "2025-11-06,2026-11-07",
                "2026-11-07,2026-11-7",
                "2026-11-07, 2026-11-07T00:00",
                "2024-01-01,2025-01-01"
            },
            nullValues = "NULL")
    void rejectsInvalidPeriodBeforeIdsOrQueries_AC_004_3(String from, String to) {
        assertThatThrownBy(() -> service.dashboard(PM, from, to, "bad", "bad"))
                .isInstanceOfSatisfying(InvalidDashboardFilterException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG39"));
        verifyNoInteractions(repository);
    }

    @Test
    void acceptsExactly366DaysIncludingLeapDay_AC_004_3() {
        var result = service.dashboard(ADMIN, "2024-01-01", "2024-12-31", null, null);
        assertThat(result.outcomes().perDay()).hasSize(366);
        assertThat(result.outcomes().perDay())
                .extracting(DayOutcome::date)
                .containsExactlyElementsOf(LocalDate.of(2024, 1, 1)
                        .datesUntil(LocalDate.of(2025, 1, 1))
                        .toList());
    }

    @Test
    void boundsIncludeWholeVietnamDay_AC_004_3() {
        var period = DashboardPeriod.parse("2026-11-07", "2026-11-07", CLOCK);
        assertThat(period.start()).isEqualTo(Instant.parse("2026-11-06T17:00:00Z"));
        assertThat(period.end()).isEqualTo(Instant.parse("2026-11-07T17:00:00Z"));
        assertThat(period.days()).containsExactly(LocalDate.of(2026, 11, 7));
    }

    @Test
    void returnsZeroFiguresAndNullRates_AC_004_1() {
        var result = service.dashboard(ADMIN, "2026-11-07", "2026-11-07", null, null);
        assertThat(result.outcomes())
                .isEqualTo(new Outcomes(
                        0,
                        0,
                        0,
                        null,
                        0,
                        0,
                        0,
                        List.of(new DayOutcome(LocalDate.of(2026, 11, 7), 0, 0, 0)),
                        List.of()));
        assertThat(result.coverage()).isEqualTo(new Coverage(0, 0, null, List.of()));
        assertThat(result.feedback()).isEqualTo(new Feedback(0, 0, null, List.of(), List.of()));
        assertThat(result.knowledgeGaps().openTopics()).isNull();
        assertThat(result.issueAssist().withAutomaticComment()).isZero();
    }

    @Test
    void aggregatesOutcomesCoverageAndPassesOptionsAndFeedback_AC_004_1_AC_004_8_AC_004_9() {
        Instant start = Instant.parse("2026-11-04T17:00:00Z");
        Instant end = Instant.parse("2026-11-07T17:00:00Z");
        var options = new Options(
                List.of(new DepartmentOption(DEPARTMENT, "IT")),
                List.of(new ProjectOption(PROJECT, "APP", DEPARTMENT)));
        var ticketProjects = List.of(PROJECT, PROJECT_2);
        var feedback = new Feedback(3, 1, 0.75, List.of(new TicketFeedback(TICKET, "VPN fix", 3, 1, 0.75)), List.of());
        when(repository.findOptions(null)).thenReturn(options);
        when(repository.findTicketProjectIds(null, null)).thenReturn(ticketProjects);
        when(repository.findOutcomeCounts(ticketProjects, start, end, ZONE))
                .thenReturn(List.of(
                        new OutcomeCount(LocalDate.of(2026, 11, 5), PROJECT, "APP", 2, 1, 0),
                        new OutcomeCount(LocalDate.of(2026, 11, 7), PROJECT, "APP", 1, 0, 1),
                        new OutcomeCount(LocalDate.of(2026, 11, 5), PROJECT_2, "OPS", 1, 0, 0)));
        when(repository.findTicketStatusCounts(ticketProjects))
                .thenReturn(List.of(
                        new TicketStatusCount(DEPARTMENT, "IT", "PUBLISHED", 3),
                        new TicketStatusCount(DEPARTMENT, "IT", "PENDING_REVIEW", 1)));
        when(repository.findFeedback(ticketProjects, start, end)).thenReturn(feedback);

        var result = service.dashboard(ADMIN, "2026-11-05", "2026-11-07", null, null);

        assertThat(result.options()).isEqualTo(options);
        assertThat(result.outcomes())
                .isEqualTo(new Outcomes(
                        4,
                        1,
                        1,
                        4.0 / 6.0,
                        1,
                        0,
                        0,
                        List.of(
                                new DayOutcome(LocalDate.of(2026, 11, 5), 3, 1, 0),
                                new DayOutcome(LocalDate.of(2026, 11, 6), 0, 0, 0),
                                new DayOutcome(LocalDate.of(2026, 11, 7), 1, 0, 1)),
                        List.of(
                                new ProjectOutcome(PROJECT, "APP", 3, 1, 1),
                                new ProjectOutcome(PROJECT_2, "OPS", 1, 0, 0))));
        assertThat(result.coverage())
                .isEqualTo(new Coverage(3, 4, 0.75, List.of(new DepartmentCoverage(DEPARTMENT, "IT", 3, 4, 0.75))));
        assertThat(result.feedback()).isEqualTo(feedback);
    }

    @Test
    void scopesPmToOwnDepartmentAndAcceptsOwnFilter_AC_004_4() {
        when(repository.findUserDepartments(PM.id())).thenReturn(Set.of(7L));
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Own")));
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new Project(PROJECT, 7)));
        assertThat(DashboardScope.resolve(PM, null, null, repository))
                .isEqualTo(new DashboardScope(Set.of(7L), null, Set.of(7L)));
        assertThat(DashboardScope.resolve(PM, DEPARTMENT.toString(), PROJECT.toString(), repository))
                .isEqualTo(new DashboardScope(Set.of(7L), PROJECT, Set.of(7L)));
        service.dashboard(PM, null, null, DEPARTMENT.toString(), null);
        verify(repository).findOptions(Set.of(7L));
        verify(repository, never()).findManagedDepartments(any());
    }

    @Test
    void scopesPmToEveryOwnDepartmentAndNarrowsToOne_AC_004_4() {
        when(repository.findUserDepartments(PM.id())).thenReturn(Set.of(7L, 8L));
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Own")));

        assertThat(DashboardScope.resolve(PM, null, null, repository))
                .isEqualTo(new DashboardScope(Set.of(7L, 8L), null, Set.of(7L, 8L)));
        assertThat(DashboardScope.resolve(PM, DEPARTMENT.toString(), null, repository))
                .isEqualTo(new DashboardScope(Set.of(7L), null, Set.of(7L, 8L)));
        verify(repository, never()).findManagedDepartments(any());
    }

    @Test
    void narrowsFiguresButKeepsAllManagedDepartmentOptions_AC_004_4_AC_004_13_BUG_608() {
        var managed = Set.of(7L, 8L);
        when(repository.findManagedDepartments(PM.id())).thenReturn(managed);
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Chosen")));
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new Project(PROJECT, 8)));

        assertThat(DashboardScope.resolve(PM, null, PROJECT.toString(), repository))
                .isEqualTo(new DashboardScope(managed, PROJECT, managed));
        service.dashboard(PM, null, null, DEPARTMENT.toString(), null);
        verify(repository).findTicketProjectIds(Set.of(7L), null);
        verify(repository).findOptions(managed);
    }

    @Test
    void rejectsManagedProjectOutsideSelectedDepartmentWithBadRequest_AC_004_7_BUG_608() {
        when(repository.findManagedDepartments(PM.id())).thenReturn(Set.of(7L, 8L));
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Chosen")));
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new Project(PROJECT, 8)));
        assertThatThrownBy(() -> service.dashboard(PM, null, null, DEPARTMENT.toString(), PROJECT.toString()))
                .isInstanceOfSatisfying(InvalidDashboardFilterException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
    }

    @ParameterizedTest
    @MethodSource("pmOutOfScopeOrUnknownFilters")
    void rejectsPmOutOfScopeOrUnknownFilter_AC_004_5(
            String departmentId, String projectId, Optional<Department> department, Optional<Project> project) {
        when(repository.findUserDepartments(PM.id())).thenReturn(Set.of(7L));
        when(repository.findDepartment(DEPARTMENT)).thenReturn(department);
        when(repository.findProject(PROJECT)).thenReturn(project);
        assertThatThrownBy(() -> service.dashboard(PM, null, null, departmentId, projectId))
                .isInstanceOfSatisfying(AccessDeniedException.class, e -> assertThat(e.getMessage())
                        .isEqualTo("MSG08"));
        verify(repository, never()).findOptions(any());
        verify(repository, never()).findTicketProjectIds(any(), any());
    }

    @ParameterizedTest
    @MethodSource("pmWithoutDepartmentFilters")
    void rejectsPmWithNoDepartmentsBeforeIdLookup_AC_004_5_BUG_608(String departmentId, String projectId) {
        assertThatThrownBy(() -> service.dashboard(PM, null, null, departmentId, projectId))
                .isInstanceOfSatisfying(AccessDeniedException.class, e -> assertThat(e.getMessage())
                        .isEqualTo("MSG08"));
        verify(repository).findUserDepartments(PM.id());
        verify(repository).findManagedDepartments(PM.id());
        verifyNoMoreInteractions(repository);
    }

    @Test
    void allowsAdminWorkspaceDepartmentAndProjectScopes_AC_004_6() {
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Chosen")));
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new Project(PROJECT, 7)));
        assertThat(DashboardScope.resolve(ADMIN, null, null, repository))
                .isEqualTo(new DashboardScope(null, null, null));
        assertThat(DashboardScope.resolve(ADMIN, DEPARTMENT.toString(), null, repository))
                .isEqualTo(new DashboardScope(Set.of(7L), null, null));
        assertThat(DashboardScope.resolve(ADMIN, null, PROJECT.toString(), repository))
                .isEqualTo(new DashboardScope(null, PROJECT, null));
        assertThat(DashboardScope.resolve(ADMIN, DEPARTMENT.toString(), PROJECT.toString(), repository))
                .isEqualTo(new DashboardScope(Set.of(7L), PROJECT, null));
        service.dashboard(ADMIN, null, null, DEPARTMENT.toString(), PROJECT.toString());
        verify(repository).findOptions(null);
    }

    @Test
    void prioritizesAdminRoleOverPmWithoutDepartment_AC_004_6() {
        var both = new TSolveUser(PM.id(), PM.email(), PM.fullName(), Set.of(Role.ADMIN, Role.PROJECT_MANAGER));
        assertThat(DashboardScope.resolve(both, null, null, repository))
                .isEqualTo(new DashboardScope(null, null, null));
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @MethodSource("malformedIds")
    void rejectsMalformedIdsBeforeLookup_AC_004_7(String departmentId, String projectId) {
        assertThatThrownBy(() -> service.dashboard(ADMIN, null, null, departmentId, projectId))
                .isInstanceOfSatisfying(InvalidDashboardFilterException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsAdminProjectOutsideSelectedDepartmentWithBadRequest_AC_004_7() {
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(7, DEPARTMENT, "Chosen")));
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new Project(PROJECT, 8)));
        assertThatThrownBy(() -> service.dashboard(ADMIN, null, null, DEPARTMENT.toString(), PROJECT.toString()))
                .isInstanceOfSatisfying(InvalidDashboardFilterException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
    }

    @ParameterizedTest
    @MethodSource("unknownAdminIds")
    void answersNotFoundForUnknownIdsToAdmins_AC_004_7(String departmentId, String projectId) {
        assertThatThrownBy(() -> service.dashboard(ADMIN, null, null, departmentId, projectId))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verify(repository, never()).findOptions(any());
    }

    private static Stream<Arguments> pmOutOfScopeOrUnknownFilters() {
        return Stream.of(
                Arguments.of(
                        DEPARTMENT.toString(),
                        null,
                        Optional.of(new Department(8, DEPARTMENT, "Other")),
                        Optional.empty()),
                Arguments.of(null, PROJECT.toString(), Optional.empty(), Optional.of(new Project(PROJECT, 8))),
                Arguments.of(DEPARTMENT.toString(), null, Optional.empty(), Optional.empty()),
                Arguments.of(null, PROJECT.toString(), Optional.empty(), Optional.empty()));
    }

    private static Stream<Arguments> pmWithoutDepartmentFilters() {
        return Stream.of(Arguments.of(null, null), Arguments.of(DEPARTMENT.toString(), PROJECT.toString()));
    }

    private static Stream<Arguments> malformedIds() {
        List<String> invalid = List.of(
                "",
                "bad",
                "1-1-1-1-1",
                "00000000000000000000000000000011",
                " 00000000-0000-0000-0000-000000000011",
                "00000000-0000-0000-0000-000000000011 ");
        return Stream.concat(
                invalid.stream().map(id -> Arguments.of(id, null)),
                invalid.stream().map(id -> Arguments.of(DEPARTMENT.toString(), id)));
    }

    private static Stream<Arguments> unknownAdminIds() {
        return Stream.of(Arguments.of(DEPARTMENT.toString(), null), Arguments.of(null, PROJECT.toString()));
    }

    private static TSolveUser user(Role role) {
        return new TSolveUser(
                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                "user@example.test",
                "Test User",
                Set.of(role));
    }
}
