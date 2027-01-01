package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.MessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ProjectIssueTypeResponse;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectAssistHistoryRepository;
import vn.tsolve.project.repository.ProjectIssueTypeRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;
import vn.tsolve.review.service.NeedsUpdateDefaultsReader;
import vn.tsolve.review.service.impl.NeedsUpdateDefaultsReaderImpl;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.service.TrackerProjectService;

@ExtendWith(MockitoExtension.class)
class ProjectSettingsServiceImplTest {
    private static final UUID WORKSPACE = new UUID(574, 300);
    private static final UUID CALLER = new UUID(574, 301);
    private static final UUID PROJECT = new UUID(574, 302);
    private static final UUID DEPT = new UUID(574, 303);
    private static final UUID RESOLVER = new UUID(574, 304);
    private static final UUID NON_RESOLVER = new UUID(574, 305);

    private static final TrackerIssueTypes JIRA_TYPES = TrackerIssueTypes.found(List.of(
            new TrackerIssueType("10015", "Task", false, 0),
            new TrackerIssueType("10000", "Epic", false, 1),
            new TrackerIssueType("10016", "Sub-task", true, -1)));

    @Mock
    private TenantScope scope;

    @Mock
    private ProjectSettingsRepository repository;

    @Mock
    private ProjectIssueTypeRepository issueTypes;

    @Mock
    private ProjectAssistHistoryRepository assistHistory;

    @Mock
    private ProjectPeople people;

    @Mock
    private TrackerProjectService tracker;

    @Mock
    private AuditService audit;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private TransactionStatus transactionStatus;

    private ProjectSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProjectSettingsServiceImpl(
                scope,
                repository,
                issueTypes,
                assistHistory,
                people,
                tracker,
                audit,
                transactionManager,
                new TriageProperties(0.7, 0.85),
                new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(new MockEnvironment())));
        TSolveUser pm = new TSolveUser(CALLER, "pm@example.test", "PM", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(pm, null, pm.authorities()));
        lenient().when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        lenient().when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
        lenient().when(people.resolvers(PROJECT)).thenReturn(Set.of(RESOLVER));
        lenient().when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("settingsWithDefaults")
    void returnsStoredSettingsWithConfiguredOrFallbackDefaults_AC_018_1_AC_019_1_AC_021_1(
            String scenario,
            TriageProperties triageProperties,
            NeedsUpdateDefaultsReader defaultsReader,
            ProjectDetailRow stored,
            ProjectSettingsResponse expected) {
        ProjectSettingsServiceImpl configured = new ProjectSettingsServiceImpl(
                scope,
                repository,
                issueTypes,
                assistHistory,
                people,
                tracker,
                audit,
                transactionManager,
                triageProperties,
                defaultsReader);
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(stored));

        ProjectSettingsResponse result = configured.getSettings(PROJECT);

        assertThat(result).isEqualTo(expected);
        verifyNoInteractions(tracker, audit);
    }

    private static Stream<Arguments> settingsWithDefaults() {
        return Stream.of(
                Arguments.of(
                        "configured environment defaults and null reviewRange fallback",
                        new TriageProperties(0.75, 0.85),
                        (NeedsUpdateDefaultsReader)
                                () -> new NeedsUpdateDefaultValues(new BigDecimal("0.60"), 8, 4, 45),
                        detail(ProjectStatus.ACTIVE, true, null, false, 8, 16, null, null, null, null, null, null),
                        new ProjectSettingsResponse(
                                true,
                                null,
                                new ProjectSettingsResponse.AutoClose(false, 8, 16),
                                null,
                                new ProjectSettingsResponse.NeedsUpdate(null, null, null, null),
                                3,
                                null,
                                new ProjectSettingsResponse.Defaults(
                                        new BigDecimal("0.75"), new BigDecimal("0.60"), 8, 4, 45))),
                Arguments.of(
                        "unset environment fallback defaults",
                        new TriageProperties(0.7, 0.85),
                        new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(new MockEnvironment())),
                        defaultActiveDetail(),
                        new ProjectSettingsResponse(
                                true,
                                null,
                                new ProjectSettingsResponse.AutoClose(false, 8, 16),
                                null,
                                new ProjectSettingsResponse.NeedsUpdate(null, null, null, null),
                                3,
                                null,
                                new ProjectSettingsResponse.Defaults(
                                        new BigDecimal("0.7"), new BigDecimal("0.5"), 5, 2, 30))));
    }

    @Test
    void allowsActiveAdminToReadAndWriteSettings_AC_018_1_AC_018_10() {
        given(people.isProjectManager(CALLER, PROJECT)).willReturn(false);
        given(repository.isActiveAdmin(CALLER)).willReturn(true);
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));

        assertThat(service.getSettings(PROJECT).assistEnabled()).isTrue();
    }

    @Test
    void refusesUnauthorizedCallerOnGetAndPutSettings_AC_018_10() {
        given(people.isProjectManager(CALLER, PROJECT)).willReturn(false);
        given(repository.isActiveAdmin(CALLER)).willReturn(false);
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));

        assertThatThrownBy(() -> service.getSettings(PROJECT)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateSettings(PROJECT, validRequest()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    @Test
    void answersNotFoundForUnknownProjectOnGetAndPutSettings_AC_001_4() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSettings(PROJECT))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        assertThatThrownBy(() -> service.updateSettings(PROJECT, validRequest()))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    @Test
    void refusesPutOnRemovedProject_AC_018_6() {
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(
                        detail(ProjectStatus.REMOVED, true, null, false, 8, 16, null, null, null, null, null, 3)));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, validRequest()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    @Test
    void refusesPutWhenProjectBecomesRemovedBeforeWriteTransactionCommits_AC_018_6() {
        ProjectDetailRow removed =
                detail(ProjectStatus.REMOVED, true, null, false, 8, 16, null, null, null, null, null, 3);
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(defaultActiveDetail()), Optional.of(removed));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, validRequest()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verify(repository).lockProject(PROJECT);
        verifyNoInteractions(tracker, audit, assistHistory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("decimalUpdateCases")
    void normalizesDecimalsUpdatesSettingsAndAuditsDiff_AC_018_2_AC_018_3_AC_018_9_AC_021_4_W_E6(
            String scenario,
            ProjectDetailRow before,
            ProjectSettingsRequest request,
            ProjectDetailRow after,
            List<String> expectedChangedKeys) {
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(before), Optional.of(before), Optional.of(after));

        ProjectSettingsResponse saved = service.updateSettings(PROJECT, request);

        ProjectSettingsRow expected = after.settings();
        assertThat(saved.assistEnabled()).isEqualTo(expected.assistEnabled());
        assertThat(saved.confidenceThreshold()).isEqualByComparingTo(expected.confidenceThreshold());
        assertThat(saved.reviewRange()).isEqualTo(after.reviewRange());
        assertThat(saved.defaultResolverId()).isEqualTo(expected.defaultResolverId());
        assertThat(saved.needsUpdate().helpfulRate()).isEqualTo(expected.needsUpdateHelpfulRate());
        verify(repository)
                .updateSettings(
                        PROJECT,
                        expected.assistEnabled(),
                        expected.confidenceThreshold(),
                        expected.autoCloseEnabled(),
                        expected.autoCloseReminderHours(),
                        expected.autoCloseCloseHours(),
                        expected.defaultResolverId(),
                        expected.needsUpdateHelpfulRate(),
                        expected.needsUpdateMinRatings(),
                        expected.needsUpdateWrongMarks(),
                        expected.needsUpdateWrongDays(),
                        after.reviewRange());
        verify(assistHistory)
                .recordThresholdChange(
                        PROJECT, before.settings().confidenceThreshold(), expected.confidenceThreshold());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(audit)
                .record(
                        eq(AuditAction.TRACKER_CONFIGURATION_CHANGE),
                        eq("PROJECT"),
                        eq(PROJECT),
                        detailsCaptor.capture());
        assertThat(detailsCaptor.getValue()).containsEntry("operation", "SETTINGS");
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> changes =
                (Map<String, Map<String, Object>>) detailsCaptor.getValue().get("changes");
        assertThat(changes.keySet()).containsExactlyInAnyOrderElementsOf(expectedChangedKeys);
        assertThat(changes.get("confidenceThreshold"))
                .containsEntry("before", before.settings().confidenceThreshold())
                .containsEntry("after", expected.confidenceThreshold());
        assertThat(changes.get("needsUpdate.helpfulRate"))
                .containsEntry("before", before.settings().needsUpdateHelpfulRate())
                .containsEntry("after", expected.needsUpdateHelpfulRate());
        verifyNoInteractions(tracker);
    }

    private static Stream<Arguments> decimalUpdateCases() {
        return Stream.of(
                Arguments.of(
                        "sets all overrides with normalized decimal scales",
                        defaultActiveDetail(),
                        new ProjectSettingsRequest(
                                false,
                                new BigDecimal("0.7"),
                                new ProjectSettingsRequest.AutoClose(
                                        false, BigDecimal.valueOf(6), BigDecimal.valueOf(10)),
                                RESOLVER,
                                new ProjectSettingsRequest.NeedsUpdate(
                                        new BigDecimal("0.4"),
                                        BigDecimal.valueOf(10),
                                        BigDecimal.valueOf(3),
                                        BigDecimal.valueOf(14)),
                                BigDecimal.valueOf(5),
                                null),
                        detail(
                                ProjectStatus.ACTIVE,
                                false,
                                new BigDecimal("0.70"),
                                false,
                                6,
                                10,
                                RESOLVER,
                                new BigDecimal("0.40"),
                                10,
                                3,
                                14,
                                5),
                        List.of(
                                "assistEnabled",
                                "confidenceThreshold",
                                "autoClose.reminderHours",
                                "autoClose.closeHours",
                                "defaultResolverId",
                                "needsUpdate.helpfulRate",
                                "needsUpdate.minRatings",
                                "needsUpdate.wrongMarks",
                                "needsUpdate.wrongDays",
                                "reviewRange")),
                Arguments.of(
                        "changes non-null threshold and clears helpfulRate override",
                        detail(
                                ProjectStatus.ACTIVE,
                                true,
                                new BigDecimal("0.70"),
                                false,
                                8,
                                16,
                                null,
                                new BigDecimal("0.50"),
                                null,
                                null,
                                null,
                                3),
                        new ProjectSettingsRequest(
                                true,
                                new BigDecimal("0.80"),
                                new ProjectSettingsRequest.AutoClose(
                                        false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                                null,
                                new ProjectSettingsRequest.NeedsUpdate(null, null, null, null),
                                BigDecimal.valueOf(3),
                                null),
                        detail(
                                ProjectStatus.ACTIVE,
                                true,
                                new BigDecimal("0.80"),
                                false,
                                8,
                                16,
                                null,
                                null,
                                null,
                                null,
                                null,
                                3),
                        List.of("confidenceThreshold", "needsUpdate.helpfulRate")));
    }

    @Test
    void recordsNoAuditAndSkipsUpdateWhenNothingChanged_AC_018_2() {
        ProjectDetailRow current = detail(
                ProjectStatus.ACTIVE,
                true,
                new BigDecimal("0.70"),
                false,
                8,
                16,
                null,
                new BigDecimal("0.50"),
                5,
                2,
                30,
                null);
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(current));

        ProjectSettingsRequest same = new ProjectSettingsRequest(
                true,
                new BigDecimal("0.7"),
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                new ProjectSettingsRequest.NeedsUpdate(
                        new BigDecimal("0.5"), BigDecimal.valueOf(5), BigDecimal.valueOf(2), BigDecimal.valueOf(30)),
                BigDecimal.valueOf(3),
                null);

        ProjectSettingsResponse result = service.updateSettings(PROJECT, same);

        assertThat(result.reviewRange()).isEqualTo(3);
        verify(repository, never())
                .updateSettings(
                        any(),
                        anyBoolean(),
                        any(),
                        anyBoolean(),
                        anyInt(),
                        anyInt(),
                        any(),
                        any(),
                        any(),
                        any(),
                        any(),
                        anyInt());
        verifyNoInteractions(audit, tracker, assistHistory);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidFieldRequests")
    void rejectsInvalidFieldValue_AC_018_3_AC_018_4_AC_019_2_AC_020_2_AC_021_2_W_E6_W_E9(
            String scenario,
            ProjectSettingsRequest request,
            String expectedField,
            String expectedCode,
            Map<String, Object> expectedParams) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrors()).anySatisfy(err -> {
                        assertThat(err.field()).isEqualTo(expectedField);
                        assertThat(err.code()).isEqualTo(expectedCode);
                        assertThat(err.params()).isEqualTo(expectedParams);
                    });
                });
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    private static Stream<Arguments> invalidFieldRequests() {
        return Stream.of(
                thresholdCase("0.45"),
                thresholdCase("0.725"),
                thresholdCase("1.00"),
                thresholdCase("-0.50"),
                thresholdCase("0.51"),
                Arguments.of(
                        "missing reviewRange",
                        requestWith(null, BigDecimal.valueOf(8), BigDecimal.valueOf(16), null, null, null),
                        "reviewRange",
                        "MSG01",
                        Map.of("field_name", "reviewRange")),
                reviewRangeCase("0"),
                reviewRangeCase("-1"),
                reviewRangeCase("2.5"),
                reviewRangeCase("2147483648"),
                autoCloseCase("reminderHours null", null, "16", "autoClose.reminderHours"),
                autoCloseCase("reminderHours below min", "1", "16", "autoClose.reminderHours"),
                autoCloseCase("reminderHours fractional", "2.5", "16", "autoClose.reminderHours"),
                autoCloseCase("reminderHours above max", "41", "16", "autoClose.reminderHours"),
                autoCloseCase("closeHours below min", "8", "0", "autoClose.closeHours"),
                autoCloseCase("closeHours fractional", "8", "1.5", "autoClose.closeHours"),
                autoCloseCase("reminder + close above 40", "25", "16", "autoClose.closeHours"),
                Arguments.of(
                        "defaultResolverId not a project resolver",
                        requestWith(
                                null,
                                BigDecimal.valueOf(8),
                                BigDecimal.valueOf(16),
                                NON_RESOLVER,
                                null,
                                BigDecimal.valueOf(3)),
                        "defaultResolverId",
                        "MSG_NEW_PI_4",
                        Map.of()),
                needsUpdateCase("-0.01", null, null, null, "needsUpdate.helpfulRate", "helpfulRate", "0.00", "1.00"),
                needsUpdateCase("1.01", null, null, null, "needsUpdate.helpfulRate", "helpfulRate", "0.00", "1.00"),
                needsUpdateCase("0.123", null, null, null, "needsUpdate.helpfulRate", "helpfulRate", "0.00", "1.00"),
                needsUpdateCase(null, "0", null, null, "needsUpdate.minRatings", "minRatings", 1, 100),
                needsUpdateCase(null, "101", null, null, "needsUpdate.minRatings", "minRatings", 1, 100),
                needsUpdateCase(null, "2.5", null, null, "needsUpdate.minRatings", "minRatings", 1, 100),
                needsUpdateCase(null, null, "0", null, "needsUpdate.wrongMarks", "wrongMarks", 1, 100),
                needsUpdateCase(null, null, "101", null, "needsUpdate.wrongMarks", "wrongMarks", 1, 100),
                needsUpdateCase(null, null, null, "0", "needsUpdate.wrongDays", "wrongDays", 1, 365),
                needsUpdateCase(null, null, null, "366", "needsUpdate.wrongDays", "wrongDays", 1, 365),
                needsUpdateCase(null, null, null, "10.5", "needsUpdate.wrongDays", "wrongDays", 1, 365));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("missingRequiredSwitchRequests")
    void rejectsMissingAssistEnabledOrAutoCloseWithMsg06_AC_018_5(String scenario, ProjectSettingsRequest invalid) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, invalid))
                .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getField()).isNull();
                });
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    private static Stream<Arguments> missingRequiredSwitchRequests() {
        return Stream.of(
                Arguments.of("null request", null),
                Arguments.of(
                        "null assistEnabled",
                        new ProjectSettingsRequest(
                                null,
                                null,
                                new ProjectSettingsRequest.AutoClose(
                                        false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                                null,
                                null,
                                BigDecimal.valueOf(3),
                                null)),
                Arguments.of(
                        "null autoClose",
                        new ProjectSettingsRequest(true, null, null, null, null, BigDecimal.valueOf(3), null)),
                Arguments.of(
                        "null autoClose.enabled",
                        new ProjectSettingsRequest(
                                true,
                                null,
                                new ProjectSettingsRequest.AutoClose(
                                        null, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                                null,
                                null,
                                BigDecimal.valueOf(3),
                                null)));
    }

    @Test
    void checksJiraDoneStatusesBeforeTransactionWhenTurningAutoCloseOn_AC_019_3() {
        ProjectDetailRow before = defaultActiveDetail();
        ProjectDetailRow after = detail(ProjectStatus.ACTIVE, true, null, true, 8, 16, null, null, null, null, null, 3);
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(before), Optional.of(before), Optional.of(after));
        given(tracker.findProject("OPS"))
                .willReturn(TrackerProjectLookup.found(
                        "OPS", List.of(new TrackerStatus("1", "Open", false), new TrackerStatus("2", "Done", true))));

        ProjectSettingsRequest turnOn = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(true, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3),
                null);

        ProjectSettingsResponse result = service.updateSettings(PROJECT, turnOn);

        assertThat(result.autoClose().enabled()).isTrue();
        InOrder order = inOrder(tracker, transactionManager, repository, audit);
        order.verify(tracker).findProject("OPS");
        order.verify(transactionManager).getTransaction(any());
        order.verify(repository).lockProject(PROJECT);
        order.verify(audit).record(eq(AuditAction.TRACKER_CONFIGURATION_CHANGE), eq("PROJECT"), eq(PROJECT), any());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("autoCloseJiraFailures")
    void refusesTurningAutoCloseOnWhenJiraHasNoDoneStatusOrFails_AC_019_3_AC_019_4_W_E8(
            String scenario,
            TrackerProjectLookup lookup,
            Class<? extends RuntimeException> expectedType,
            String expectedCode,
            Map<String, Object> expectedParams) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(tracker.findProject("OPS")).willReturn(lookup);

        ProjectSettingsRequest turnOn = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(true, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3),
                null);

        assertThatThrownBy(() -> service.updateSettings(PROJECT, turnOn))
                .isInstanceOf(expectedType)
                .extracting("code", "params")
                .containsExactly(expectedCode, expectedParams);
        verifyNoInteractions(audit, transactionManager);
    }

    private static Stream<Arguments> autoCloseJiraFailures() {
        return Stream.of(
                Arguments.of(
                        "no Done status in Jira",
                        TrackerProjectLookup.found("OPS", List.of(new TrackerStatus("1", "Open", false))),
                        BusinessRuleException.class,
                        "MSG_NEW_PI_5",
                        Map.of("project_key", "OPS")),
                Arguments.of(
                        "Jira NOT_FOUND",
                        TrackerProjectLookup.failed(Outcome.NOT_FOUND),
                        ProjectTrackerUnavailableException.class,
                        "MSG06",
                        Map.of()),
                Arguments.of(
                        "Jira DENIED",
                        TrackerProjectLookup.failed(Outcome.DENIED),
                        ProjectTrackerUnavailableException.class,
                        "MSG06",
                        Map.of()),
                Arguments.of(
                        "Jira UNAVAILABLE",
                        TrackerProjectLookup.failed(Outcome.UNAVAILABLE),
                        ProjectTrackerUnavailableException.class,
                        "MSG06",
                        Map.of()));
    }

    @Test
    void skipsJiraCallWhenKeepingAutoCloseOnOrTurningItOff_AC_019_5_W_E7() {
        ProjectDetailRow alreadyOn =
                detail(ProjectStatus.ACTIVE, true, null, true, 8, 16, null, null, null, null, null, 3);
        ProjectDetailRow updated =
                detail(ProjectStatus.ACTIVE, true, null, true, 4, 16, null, null, null, null, null, 3);
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(alreadyOn), Optional.of(alreadyOn), Optional.of(updated));

        ProjectSettingsRequest changeHours = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(true, BigDecimal.valueOf(4), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3),
                null);

        service.updateSettings(PROJECT, changeHours);

        verifyNoInteractions(tracker);
    }

    @Test
    void rejectsDefaultResolverRemovedBeforeWriteTransactionCommits_AC_020_2_W_E9() {
        ProjectDetailRow current = defaultActiveDetail();
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(current));
        given(people.resolvers(PROJECT)).willReturn(Set.of(RESOLVER), Set.of());

        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                RESOLVER,
                null,
                BigDecimal.valueOf(3),
                null);

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo("defaultResolverId");
                            assertThat(err.code()).isEqualTo("MSG_NEW_PI_4");
                        }));
        verifyNoInteractions(audit);
    }

    @Test
    void listsTheJiraIssueTypesInOrder_AC_024_1() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(tracker.issueTypes("OPS")).willReturn(JIRA_TYPES);

        assertThat(service.listIssueTypes(PROJECT))
                .containsExactly(
                        new ProjectIssueTypeResponse("10015", "Task", true),
                        new ProjectIssueTypeResponse("10000", "Epic", false),
                        new ProjectIssueTypeResponse("10016", "Sub-task", false));
        verifyNoInteractions(transactionManager);
    }

    @Test
    void refusesAStrangerAndAnswersUnavailableWhenJiraCannotBeRead_AC_024_1_AC_024_2() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(tracker.issueTypes("OPS")).willReturn(TrackerIssueTypes.failed(Outcome.NOT_FOUND));
        assertThatThrownBy(() -> service.listIssueTypes(PROJECT))
                .isInstanceOf(ProjectTrackerUnavailableException.class);

        given(people.isProjectManager(CALLER, PROJECT)).willReturn(false);
        assertThatThrownBy(() -> service.listIssueTypes(PROJECT)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void storesAChangedListOnceEachAndAuditsTheNames_AC_024_3() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(issueTypes.find(PROJECT))
                .willReturn(
                        Optional.of(List.of("10015", "777")),
                        Optional.of(List.of("10015", "777")),
                        Optional.of(List.of("10000", "10015")));
        given(tracker.issueTypes("OPS")).willReturn(JIRA_TYPES);

        ProjectSettingsResponse saved =
                service.updateSettings(PROJECT, withIssueTypes(List.of("10000", "10015", "10000")));

        assertThat(saved.issueTypeIds()).containsExactly("10000", "10015");
        InOrder order = inOrder(tracker, transactionManager, issueTypes);
        order.verify(tracker).issueTypes("OPS");
        order.verify(transactionManager).getTransaction(any());
        order.verify(issueTypes).update(PROJECT, List.of("10000", "10015"));
        assertThat(auditedIssueTypes())
                .containsEntry("before", List.of("Task", "777"))
                .containsEntry("after", List.of("Epic", "Task"));
    }

    @Test
    void returnsToTheDefaultWithoutAskingJira_AC_024_3_AC_024_5() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(issueTypes.find(PROJECT))
                .willReturn(Optional.of(List.of("10015")), Optional.of(List.of("10015")), Optional.empty());

        assertThat(service.updateSettings(PROJECT, withIssueTypes(null)).issueTypeIds())
                .isNull();

        verify(issueTypes).update(PROJECT, null);
        verifyNoInteractions(tracker);
        assertThat(auditedIssueTypes()).containsEntry("after", "Default");
    }

    @Test
    void changesNothingForTheSameTypesInAnotherOrder_AC_018_2_AC_024_5() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(issueTypes.find(PROJECT)).willReturn(Optional.of(List.of("10015", "777")));

        service.updateSettings(PROJECT, withIssueTypes(List.of("777", "10015")));

        verify(issueTypes, never()).update(any(), any());
        verifyNoInteractions(tracker, audit);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedIssueTypes")
    void storesNothingForTypesThatCannotBeSaved_AC_024_4_AC_024_5(
            String scenario, List<String> ids, TrackerIssueTypes jira, int status, String code) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        lenient().when(tracker.issueTypes("OPS")).thenReturn(jira);

        assertThatThrownBy(() -> service.updateSettings(PROJECT, withIssueTypes(ids)))
                .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(status);
                    if (e instanceof InvalidFieldsException invalid) {
                        assertThat(invalid.getErrors()).singleElement().satisfies(error -> {
                            assertThat(error.field()).isEqualTo("issueTypeIds");
                            assertThat(error.code()).isEqualTo(code);
                        });
                    } else {
                        assertThat(e.getCode()).isEqualTo(code);
                    }
                });
        verify(issueTypes, never()).update(any(), any());
        verifyNoInteractions(audit, transactionManager);
    }

    private static Stream<Arguments> refusedIssueTypes() {
        return Stream.of(
                Arguments.of("empty list", List.of(), JIRA_TYPES, 400, "MSG01"),
                Arguments.of("type gone from Jira", List.of("10015", "777"), JIRA_TYPES, 400, "MSG_NEW_PI_15"),
                Arguments.of("null id", Arrays.asList("10015", null), JIRA_TYPES, 400, "MSG_NEW_PI_15"),
                Arguments.of(
                        "Jira down", List.of("10015"), TrackerIssueTypes.failed(Outcome.UNAVAILABLE), 503, "MSG06"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> auditedIssueTypes() {
        ArgumentCaptor<Map<String, Object>> details = ArgumentCaptor.forClass(Map.class);
        verify(audit)
                .record(eq(AuditAction.TRACKER_CONFIGURATION_CHANGE), eq("PROJECT"), eq(PROJECT), details.capture());
        return ((Map<String, Map<String, Object>>) details.getValue().get("changes")).get("issueTypeIds");
    }

    private static ProjectSettingsRequest withIssueTypes(List<String> ids) {
        return new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3),
                ids);
    }

    private static Arguments thresholdCase(String raw) {
        return Arguments.of(
                "threshold " + raw,
                requestWith(
                        new BigDecimal(raw),
                        BigDecimal.valueOf(8),
                        BigDecimal.valueOf(16),
                        null,
                        null,
                        BigDecimal.valueOf(3)),
                "confidenceThreshold",
                "MSG_NEW_PI_1",
                Map.of());
    }

    private static Arguments reviewRangeCase(String raw) {
        return Arguments.of(
                "reviewRange " + raw,
                requestWith(null, BigDecimal.valueOf(8), BigDecimal.valueOf(16), null, null, new BigDecimal(raw)),
                "reviewRange",
                "MSG44",
                Map.of());
    }

    private static Arguments autoCloseCase(String name, String reminder, String close, String expectedField) {
        return Arguments.of(
                name,
                requestWith(null, decimal(reminder), decimal(close), null, null, BigDecimal.valueOf(3)),
                expectedField,
                "MSG_NEW_PI_2",
                Map.of());
    }

    private static Arguments needsUpdateCase(
            String helpfulRate,
            String minRatings,
            String wrongMarks,
            String wrongDays,
            String field,
            String fieldName,
            Object min,
            Object max) {
        return Arguments.of(
                field + "=" + helpfulRate + "/" + minRatings + "/" + wrongMarks + "/" + wrongDays,
                requestWith(
                        null,
                        BigDecimal.valueOf(8),
                        BigDecimal.valueOf(16),
                        null,
                        new ProjectSettingsRequest.NeedsUpdate(
                                decimal(helpfulRate), decimal(minRatings), decimal(wrongMarks), decimal(wrongDays)),
                        BigDecimal.valueOf(3)),
                field,
                "MSG_NEW_PI_3",
                Map.of("field_name", fieldName, "min", min, "max", max));
    }

    private static ProjectSettingsRequest requestWith(
            BigDecimal threshold,
            BigDecimal reminder,
            BigDecimal close,
            UUID defaultResolverId,
            ProjectSettingsRequest.NeedsUpdate needsUpdate,
            BigDecimal reviewRange) {
        return new ProjectSettingsRequest(
                true,
                threshold,
                new ProjectSettingsRequest.AutoClose(false, reminder, close),
                defaultResolverId,
                needsUpdate,
                reviewRange,
                null);
    }

    private static BigDecimal decimal(String value) {
        return value == null || value.isBlank() ? null : new BigDecimal(value);
    }

    private static ProjectSettingsRequest validRequest() {
        return new ProjectSettingsRequest(
                true,
                new BigDecimal("0.70"),
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                new ProjectSettingsRequest.NeedsUpdate(null, null, null, null),
                BigDecimal.valueOf(3),
                null);
    }

    private static ProjectDetailRow defaultActiveDetail() {
        return detail(ProjectStatus.ACTIVE, true, null, false, 8, 16, null, null, null, null, null, 3);
    }

    private static ProjectDetailRow detail(
            ProjectStatus status,
            boolean assistEnabled,
            BigDecimal confidenceThreshold,
            boolean autoCloseEnabled,
            int reminderHours,
            int closeHours,
            UUID defaultResolverId,
            BigDecimal helpfulRate,
            Integer minRatings,
            Integer wrongMarks,
            Integer wrongDays,
            Integer reviewRange) {
        ProjectSettingsRow settingsRow = new ProjectSettingsRow(
                PROJECT,
                status,
                DEPT,
                assistEnabled,
                confidenceThreshold,
                autoCloseEnabled,
                reminderHours,
                closeHours,
                defaultResolverId,
                helpfulRate,
                minRatings,
                wrongMarks,
                wrongDays);
        return new ProjectDetailRow(settingsRow, "OPS", "Operations", reviewRange);
    }
}
