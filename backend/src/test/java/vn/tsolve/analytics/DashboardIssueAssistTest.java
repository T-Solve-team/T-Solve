package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.BaselineStatus;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Freshness;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectRef;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Rate;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ThresholdChange;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.analytics.repository.DashboardRepository.AutomaticComments;
import vn.tsolve.analytics.repository.DashboardRepository.Department;
import vn.tsolve.analytics.repository.DashboardRepository.Project;
import vn.tsolve.analytics.repository.DashboardRepository.ResolvedIssue;
import vn.tsolve.analytics.repository.DashboardRepository.TicketStatusCount;
import vn.tsolve.analytics.service.impl.DashboardServiceImpl;
import vn.tsolve.analytics.service.port.AssistSettings;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.SolutionUses;

class DashboardIssueAssistTest {
    private static final Instant NOW = Instant.parse("2026-11-07T12:00:00Z");
    private static final Instant START = Instant.parse("2026-11-01T17:00:00Z");
    private static final Instant END = Instant.parse("2026-11-06T17:00:00Z");
    private static final Instant ENABLED = Instant.parse("2026-10-01T02:00:00Z");
    private static final Instant BASELINE_START = Instant.parse("2026-07-01T02:00:00Z");
    private static final UUID APP = UUID.randomUUID();
    private static final UUID OPS = UUID.randomUUID();
    private static final UUID HELP = UUID.randomUUID();
    private static final UUID TICKET = UUID.randomUUID();
    private static final UUID DEPARTMENT = UUID.randomUUID();
    private static final TSolveUser ADMIN =
            new TSolveUser(UUID.randomUUID(), "admin@example.test", "Admin", Set.of(Role.ADMIN));
    private static final ProjectRef APP_REF = new ProjectRef(APP, "APP");
    private static final ProjectRef OPS_REF = new ProjectRef(OPS, "OPS");
    private static final ProjectRef HELP_REF = new ProjectRef(HELP, "HELP");
    private static final List<UUID> PROJECTS = List.of(APP, OPS, HELP);

    private final DashboardRepository repository = mock(DashboardRepository.class);
    private final StaticListableBeanFactory beans = new StaticListableBeanFactory();

    @BeforeEach
    void setUp() {
        beans.addBean("clock", Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findAssistProjects(null, null)).thenReturn(List.of(APP_REF, OPS_REF, HELP_REF));
        when(repository.findAssistCoverage(PROJECTS, START, END)).thenReturn(Rate.of(0, 0));
        when(repository.findFreshness()).thenReturn(new Freshness(NOW, false));
    }

    @Test
    void returnsRatePartsAndNullWhenDenominatorIsZero_AC_006_1() {
        assertThat(Rate.of(1, 4)).isEqualTo(new Rate(1, 4, 0.25));
        assertThat(dashboard().issueAssist().waiting()).isEqualTo(new Rate(0, 0, null));
        assertThat(dashboard().chatbot().deflection()).isEqualTo(new Rate(0, 0, null));
    }

    @Test
    void looksUpAutomaticCommentsForTheSelectedProjectAndLocalDates_AC_006_2() {
        when(repository.findProject(APP)).thenReturn(Optional.of(new Project(APP, 1)));
        when(repository.findAssistProjects(null, APP)).thenReturn(List.of(APP_REF));
        when(repository.findAutomaticComments(List.of(APP), START, END))
                .thenReturn(List.of(new AutomaticComments(APP, 2, 1, 0, 0, 1, 1, 1)));
        assertThat(dashboard(null, APP).issueAssist().withAutomaticComment()).isEqualTo(2);
        verify(repository).findAutomaticComments(List.of(APP), START, END);
    }

    @Test
    void combinesProjectOutcomeCountsWithTheSameDenominator_AC_006_3() {
        seedComments();
        var assist = dashboard().issueAssist();
        assertThat(assist.solvedAutomatically()).isEqualTo(Rate.of(3, 10));
        assertThat(assist.closedNoResponse()).isEqualTo(Rate.of(2, 10));
        assertThat(assist.handedToPerson()).isEqualTo(Rate.of(4, 10));
        assertThat(assist.waiting()).isEqualTo(Rate.of(1, 10));
    }

    @Test
    void usesReporterAnswerCountsForAccuracy_AC_006_4() {
        seedComments();
        assertThat(dashboard().issueAssist().accuracy()).isEqualTo(Rate.of(4, 7));
    }

    @Test
    void combinesCoverageUsingTheRecordedIssuePeriod_AC_006_5() {
        when(repository.findAssistCoverage(PROJECTS, START, END)).thenReturn(Rate.of(5, 8));
        assertThat(dashboard().issueAssist().coverage()).isEqualTo(Rate.of(5, 8));
        verify(repository).findAssistCoverage(PROJECTS, START, END);
    }

    @Test
    void returnsCurrentThresholdsAndOrderedChangesWithWorkspaceDefaults_AC_006_6() {
        AssistSettings settings = project -> APP.equals(project) ? OptionalDouble.of(0.85) : OptionalDouble.empty();
        beans.addBean("settings", settings);
        var history = history();
        when(history.thresholdChanges(APP, START, END))
                .thenReturn(List.of(
                        new AssistSettingsHistory.ThresholdChange(
                                END, BigDecimal.valueOf(0.85), BigDecimal.valueOf(0.9)),
                        new AssistSettingsHistory.ThresholdChange(
                                START.plusSeconds(1), BigDecimal.valueOf(0.75), BigDecimal.valueOf(0.85)),
                        new AssistSettingsHistory.ThresholdChange(START, null, BigDecimal.valueOf(0.75)),
                        new AssistSettingsHistory.ThresholdChange(
                                START.minusSeconds(1), BigDecimal.valueOf(0.85), null)));
        var thresholds = dashboard().issueAssist().thresholds();
        assertThat(thresholds.getFirst().threshold()).isEqualTo(0.85);
        assertThat(thresholds.getFirst().changes())
                .containsExactly(
                        new ThresholdChange(START, 0.72, 0.75), new ThresholdChange(START.plusSeconds(1), 0.75, 0.85));
        assertThat(thresholds.get(1).threshold()).isEqualTo(0.72);
        assertThat(thresholds.get(1).changes()).isEmpty();
    }

    @Test
    void measuresWorkingTimeAcrossAWeekendAndExcludesClosedNoResponse_AC_006_7() {
        var issue = new ResolvedIssue(
                "APP-1", APP, Instant.parse("2026-10-30T09:30:00Z"), Instant.parse("2026-11-02T02:00:00Z"), null, null);
        when(repository.findResolvedIssues(PROJECTS, START, END))
                .thenReturn(List.of(issue, resolved("APP-2", APP, 8, "CLOSED_NO_RESPONSE", null)));
        assertThat(dashboard().issueAssist().mttrHours()).isEqualTo(1.5);
    }

    @Test
    void poolsBaselineIssuesAndExcludesClosedNoResponse_AC_006_8() {
        seedBaselines();
        var appBaseline = new ArrayList<>(baseline(APP, 10, 2));
        Instant created = Instant.parse("2026-09-01T01:00:00Z");
        appBaseline.add(new ResolvedIssue(
                "BASE-CLOSED", APP, created, created.plusSeconds(9 * 3600), "CLOSED_NO_RESPONSE", null));
        when(repository.findResolvedIssues(List.of(APP), BASELINE_START, ENABLED))
                .thenReturn(appBaseline);
        var assist = dashboard().issueAssist();
        assertThat(assist.baselineMttrHours()).isEqualTo(3.3);
        assertThat(assist.baselineStatus()).isEqualTo(BaselineStatus.AVAILABLE);
        verify(repository).findResolvedIssues(List.of(APP), BASELINE_START, ENABLED);
    }

    @Test
    void rejectsNineIssuesAndUsesUnavailableHistoryStandIn_AC_006_9() {
        var withoutHistory = dashboard().issueAssist();
        assertThat(withoutHistory.projectsWithoutBaseline()).containsExactly(APP_REF, OPS_REF, HELP_REF);
        when(history().firstEnabledAt(APP)).thenReturn(Optional.of(ENABLED));
        when(repository.findResolvedIssues(List.of(APP), BASELINE_START, ENABLED))
                .thenReturn(baseline(APP, 9, 2));
        var assist = dashboard().issueAssist();
        assertThat(assist.baselineStatus()).isEqualTo(BaselineStatus.NOT_ENOUGH_DATA);
        assertThat(assist.baselineMttrHours()).isNull();
        assertThat(assist.mttrReduction()).isNull();
        assertThat(assist.hoursSaved()).isNull();
    }

    @Test
    void comparesOnlyProjectsWithBaselinesAndCanReportAnIncrease_AC_006_10() {
        seedBaselines();
        when(repository.findResolvedIssues(PROJECTS, START, END))
                .thenReturn(List.of(
                        resolved("APP-1", APP, 6, null, null),
                        resolved("OPS-1", OPS, 4, null, null),
                        resolved("HELP-1", HELP, 1, null, null)));
        assertThat(dashboard().issueAssist().mttrReduction())
                .isCloseTo(-0.5, org.assertj.core.data.Offset.offset(1e-10));
    }

    @Test
    void sumsSavingsUsingEachProjectsOwnBaseline_AC_006_11() {
        seedBaselines();
        seedComments();
        assertThat(dashboard().issueAssist().hoursSaved()).isEqualTo(8.0);
    }

    @Test
    void reportsCountsAndProjectsWithoutBaseline_AC_006_12() {
        seedBaselines();
        when(repository.findResolvedIssues(PROJECTS, START, END))
                .thenReturn(List.of(resolved("APP-1", APP, 6, null, null), resolved("HELP-1", HELP, 1, null, null)));
        var assist = dashboard().issueAssist();
        assertThat(assist.resolvedIssues()).isEqualTo(2);
        assertThat(assist.baselineIssues()).isEqualTo(30);
        assertThat(assist.projectsWithoutBaseline()).containsExactly(HELP_REF);
    }

    @Test
    void readsDepartmentDeflectionThroughTheLatestCountedDayRegardlessOfProject_AC_006_13() {
        scopeProjectToDepartment();
        LocalDate through = LocalDate.of(2026, 11, 4);
        when(repository.findCountedThrough()).thenReturn(Optional.of(through));
        when(repository.findDeflection(Set.of(1L), LocalDate.of(2026, 11, 2), through))
                .thenReturn(Rate.of(3, 8));
        var chatbot = dashboard(DEPARTMENT, APP).chatbot();
        assertThat(chatbot.countedThrough()).isEqualTo(through);
        assertThat(chatbot.deflection()).isEqualTo(Rate.of(3, 8));
    }

    @Test
    void exposesCurrentNeedsUpdateAlongsidePendingAndExpired_AC_006_14() {
        when(repository.findTicketProjectIds(null, null)).thenReturn(List.of(APP));
        when(repository.findTicketStatusCounts(List.of(APP)))
                .thenReturn(List.of(
                        new TicketStatusCount(DEPARTMENT, "IT", "NEEDS_UPDATE", 3),
                        new TicketStatusCount(DEPARTMENT, "IT", "PENDING_REVIEW", 2),
                        new TicketStatusCount(DEPARTMENT, "IT", "EXPIRED", 1)));
        var outcomes = dashboard().outcomes();
        assertThat(outcomes.needsUpdate()).isEqualTo(3);
        assertThat(outcomes.pendingReview()).isEqualTo(2);
        assertThat(outcomes.expired()).isEqualTo(1);
    }

    @Test
    void usesDepartmentPublicIdsForOpenTopicsRegardlessOfProject_AC_006_15() {
        scopeProjectToDepartment();
        assertThat(dashboard(DEPARTMENT, APP).knowledgeGaps().openTopics()).isNull();
        var topics = mock(KnowledgeGapTopics.class);
        beans.addBean("topics", topics);
        when(topics.openCount(Set.of(DEPARTMENT))).thenReturn(7L);
        assertThat(dashboard(DEPARTMENT, APP).knowledgeGaps().openTopics()).isEqualTo(7);
        verify(topics).openCount(Set.of(DEPARTMENT));
    }

    @Test
    void exposesLastSuccessfulStartEvenWhenTheLatestRunFailed_AC_006_16() {
        when(repository.findFreshness()).thenReturn(new Freshness(NOW.minusSeconds(100), true));
        assertThat(dashboard().freshness()).isEqualTo(new Freshness(NOW.minusSeconds(100), true));
    }

    @Test
    void omitsNightlyFiguresUntilAFullRunSucceeds_AC_006_17() {
        when(repository.findFreshness()).thenReturn(new Freshness(null, true));
        var result = dashboard();
        assertThat(result.issueAssist().mttrHours()).isNull();
        assertThat(result.issueAssist().baselineStatus()).isEqualTo(BaselineStatus.NOT_ENOUGH_DATA);
        assertThat(result.issueAssist().baselineMttrHours()).isNull();
        assertThat(result.issueAssist().mttrReduction()).isNull();
        assertThat(result.issueAssist().hoursSaved()).isNull();
        assertThat(result.chatbot().countedThrough()).isNull();
        assertThat(result.chatbot().deflection().value()).isNull();
    }

    @Test
    void answersReadOnlyUsingTheExistingScope_AC_006_18() {
        scopeProjectToDepartment();
        assertThat(DashboardServiceImpl.class.getAnnotation(Transactional.class).readOnly())
                .isTrue();
        dashboard(DEPARTMENT, APP);
        verify(repository).findTicketProjectIds(Set.of(1L), APP);
        verify(repository).findAssistProjects(Set.of(1L), APP);
    }

    @Test
    void translatesEvenAnAccessDeniedPortFailureToASanitizedInternalError_AC_006_19() {
        KnowledgeGapTopics topics = departments -> {
            throw new org.springframework.security.access.AccessDeniedException("private question");
        };
        beans.addBean("topics", topics);
        assertThatThrownBy(this::dashboard)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A dashboard data source failed")
                .hasNoCause();
    }

    @Test
    void countsTheSameSuggestedTicketOnlyForEligibleResolvedIssues_AC_006_20() {
        var uses = mock(SolutionUses.class);
        beans.addBean("uses", uses);
        when(repository.findResolvedIssues(PROJECTS, START, END))
                .thenReturn(List.of(
                        resolved("APP-1", APP, 1, "HANDED_TO_PERSON", TICKET),
                        resolved("APP-2", APP, 1, "REOPENED", TICKET),
                        resolved("APP-3", APP, 1, "HANDED_TO_PERSON", null),
                        resolved("APP-4", APP, 1, "SOLVED_AUTOMATICALLY", TICKET),
                        resolved("APP-5", APP, 1, "REOPENED", TICKET)));
        when(uses.forIssues(List.of("APP-1", "APP-2", "APP-5")))
                .thenReturn(Map.of(
                        "APP-1", new SolutionUse(TICKET, UUID.randomUUID(), NOW),
                        "APP-2", new SolutionUse(UUID.randomUUID(), UUID.randomUUID(), NOW)));
        assertThat(dashboard().issueAssist().resolverUse()).isEqualTo(Rate.of(1, 3));
        verify(uses).forIssues(List.of("APP-1", "APP-2", "APP-5"));
    }

    @Test
    void returnsNullResolverUseWhenThereIsNoPort_AC_006_21() {
        when(repository.findResolvedIssues(PROJECTS, START, END))
                .thenReturn(List.of(resolved("APP-1", APP, 1, "REOPENED", TICKET)));
        assertThat(dashboard().issueAssist().resolverUse()).isNull();
    }

    private KnowledgeDashboardResponse dashboard() {
        return dashboard(null, null);
    }

    private KnowledgeDashboardResponse dashboard(UUID department, UUID project) {
        var service = new DashboardServiceImpl(
                repository,
                beans.getBeanProvider(Clock.class),
                DashboardTestPorts.from(beans),
                new TriageProperties(0.72));
        return service.dashboard(
                ADMIN,
                "2026-11-02",
                "2026-11-06",
                department == null ? null : department.toString(),
                project == null ? null : project.toString());
    }

    private AssistSettingsHistory history() {
        var history = mock(AssistSettingsHistory.class);
        beans.addBean("history", history);
        return history;
    }

    private void scopeProjectToDepartment() {
        when(repository.findDepartment(DEPARTMENT)).thenReturn(Optional.of(new Department(1, DEPARTMENT, "IT")));
        when(repository.findProject(APP)).thenReturn(Optional.of(new Project(APP, 1)));
        when(repository.findDepartmentPublicIds(Set.of(1L))).thenReturn(Set.of(DEPARTMENT));
        when(repository.findAssistProjects(Set.of(1L), APP)).thenReturn(List.of(APP_REF));
        when(repository.findAssistCoverage(List.of(APP), START, END)).thenReturn(Rate.of(0, 0));
    }

    private void seedComments() {
        when(repository.findAutomaticComments(PROJECTS, START, END))
                .thenReturn(List.of(
                        new AutomaticComments(APP, 6, 2, 1, 2, 1, 2, 4),
                        new AutomaticComments(OPS, 4, 1, 1, 2, 0, 2, 3)));
    }

    private void seedBaselines() {
        var history = history();
        when(history.firstEnabledAt(APP)).thenReturn(Optional.of(ENABLED));
        when(history.firstEnabledAt(OPS)).thenReturn(Optional.of(ENABLED));
        when(repository.findResolvedIssues(List.of(APP), BASELINE_START, ENABLED))
                .thenReturn(baseline(APP, 10, 2));
        when(repository.findResolvedIssues(List.of(OPS), BASELINE_START, ENABLED))
                .thenReturn(baseline(OPS, 20, 4));
    }

    private List<ResolvedIssue> baseline(UUID project, int count, long hours) {
        Instant created = Instant.parse("2026-09-01T01:00:00Z");
        return IntStream.range(0, count)
                .mapToObj(index -> new ResolvedIssue(
                        "BASE-" + index, project, created, created.plusSeconds(hours * 3600), null, null))
                .toList();
    }

    private ResolvedIssue resolved(String key, UUID project, long hours, String outcome, UUID ticketId) {
        Instant created = Instant.parse("2026-11-06T01:00:00Z");
        return new ResolvedIssue(key, project, created, created.plusSeconds(hours * 3600), outcome, ticketId);
    }
}
