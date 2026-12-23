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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectAssistHistoryRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;
import vn.tsolve.review.service.impl.NeedsUpdateDefaultsReaderImpl;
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

    @Mock
    private TenantScope scope;

    @Mock
    private ProjectSettingsRepository repository;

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

    private MockEnvironment environment;
    private ProjectSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        environment = new MockEnvironment();
        service = new ProjectSettingsServiceImpl(
                scope,
                repository,
                assistHistory,
                people,
                tracker,
                audit,
                transactionManager,
                new TriageProperties(0.7, 0.85),
                new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(environment)));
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

    @Test
    void returnsStoredSettingsWithConfiguredEnvironmentDefaults_AC_018_1_AC_019_1_AC_021_1() {
        service = new ProjectSettingsServiceImpl(
                scope,
                repository,
                assistHistory,
                people,
                tracker,
                audit,
                transactionManager,
                new TriageProperties(0.75, 0.85),
                () -> new NeedsUpdateDefaultValues(new BigDecimal("0.60"), 8, 4, 45));
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(
                        detail(ProjectStatus.ACTIVE, true, null, false, 8, 16, null, null, null, null, null, null)));

        ProjectSettingsResponse result = service.getSettings(PROJECT);

        assertThat(result)
                .isEqualTo(new ProjectSettingsResponse(
                        true,
                        null,
                        new ProjectSettingsResponse.AutoClose(false, 8, 16),
                        null,
                        new ProjectSettingsResponse.NeedsUpdate(null, null, null, null),
                        3,
                        new ProjectSettingsResponse.Defaults(
                                new BigDecimal("0.75"), new BigDecimal("0.60"), 8, 4, 45)));
        verifyNoInteractions(tracker, audit);
    }

    @Test
    void returnsFallbackEnvironmentDefaultsWhenUnset_AC_018_1_AC_021_1() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));

        ProjectSettingsResponse result = service.getSettings(PROJECT);

        assertThat(result.defaults())
                .isEqualTo(
                        new ProjectSettingsResponse.Defaults(new BigDecimal("0.7"), new BigDecimal("0.5"), 5, 2, 30));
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
    void acceptsEquivalentThresholdNormalizedScaleAndAuditsDiff_AC_018_2_AC_018_3_AC_018_9_AC_021_4_W_E6() {
        ProjectDetailRow before = defaultActiveDetail();
        ProjectDetailRow after = detail(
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
                5);
        given(repository.findDetailByProjectId(PROJECT))
                .willReturn(Optional.of(before), Optional.of(before), Optional.of(after));

        ProjectSettingsRequest request = new ProjectSettingsRequest(
                false,
                new BigDecimal("0.7"),
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(6), BigDecimal.valueOf(10)),
                RESOLVER,
                new ProjectSettingsRequest.NeedsUpdate(
                        new BigDecimal("0.4"), BigDecimal.valueOf(10), BigDecimal.valueOf(3), BigDecimal.valueOf(14)),
                BigDecimal.valueOf(5));

        ProjectSettingsResponse saved = service.updateSettings(PROJECT, request);

        assertThat(saved.assistEnabled()).isFalse();
        assertThat(saved.confidenceThreshold()).isEqualByComparingTo("0.70");
        assertThat(saved.reviewRange()).isEqualTo(5);
        assertThat(saved.defaultResolverId()).isEqualTo(RESOLVER);
        verify(repository)
                .updateSettings(
                        PROJECT,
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
                        5);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> detailsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(audit)
                .record(
                        eq(AuditAction.TRACKER_CONFIGURATION_CHANGE),
                        eq("PROJECT"),
                        eq(PROJECT),
                        detailsCaptor.capture());
        verify(assistHistory).recordThresholdChange(PROJECT, null, new BigDecimal("0.70"));
        assertThat(detailsCaptor.getValue()).containsEntry("operation", "SETTINGS");
        @SuppressWarnings("unchecked")
        Map<String, Map<String, Object>> changes =
                (Map<String, Map<String, Object>>) detailsCaptor.getValue().get("changes");
        assertThat(changes)
                .containsKeys(
                        "assistEnabled",
                        "confidenceThreshold",
                        "autoClose.reminderHours",
                        "autoClose.closeHours",
                        "defaultResolverId",
                        "needsUpdate.helpfulRate",
                        "needsUpdate.minRatings",
                        "needsUpdate.wrongMarks",
                        "needsUpdate.wrongDays",
                        "reviewRange");
        assertThat(changes.get("confidenceThreshold"))
                .containsEntry("before", null)
                .containsEntry("after", new BigDecimal("0.70"));
        verifyNoInteractions(tracker);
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
                3);
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(current));

        ProjectSettingsRequest same = new ProjectSettingsRequest(
                true,
                new BigDecimal("0.7"),
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                new ProjectSettingsRequest.NeedsUpdate(
                        new BigDecimal("0.5"), BigDecimal.valueOf(5), BigDecimal.valueOf(2), BigDecimal.valueOf(30)),
                BigDecimal.valueOf(3));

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

    @ParameterizedTest
    @ValueSource(strings = {"0.45", "0.725", "1.00", "-0.50", "0.51"})
    void rejectsInvalidConfidenceThresholdWithMsgNewPi1_AC_018_3_W_E6(String raw) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                new BigDecimal(raw),
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrors()).anySatisfy(err -> {
                        assertThat(err.field()).isEqualTo("confidenceThreshold");
                        assertThat(err.code()).isEqualTo("MSG_NEW_PI_1");
                    });
                });
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    @Test
    void rejectsMissingReviewRangeWithMsg01_AC_018_4() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                null);

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo("reviewRange");
                            assertThat(err.code()).isEqualTo("MSG01");
                            assertThat(err.params().get("field_name")).isEqualTo("reviewRange");
                        }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "2.5", "2147483648"})
    void rejectsOutOfRangeOrFractionalReviewRangeWithMsg44_AC_018_4(String raw) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                new BigDecimal(raw));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo("reviewRange");
                            assertThat(err.code()).isEqualTo("MSG44");
                        }));
    }

    @Test
    void rejectsMissingAssistEnabledOrAutoCloseWithMsg06_AC_018_5() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest missingAssist = new ProjectSettingsRequest(
                null,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3));
        ProjectSettingsRequest missingAutoClose =
                new ProjectSettingsRequest(true, null, null, null, null, BigDecimal.valueOf(3));

        for (ProjectSettingsRequest invalid : List.of(missingAssist, missingAutoClose)) {
            assertThatThrownBy(() -> service.updateSettings(PROJECT, invalid))
                    .isInstanceOfSatisfying(MessageCodeException.class, e -> {
                        assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(e.getCode()).isEqualTo("MSG06");
                        assertThat(e.getField()).isNull();
                    });
        }
        verifyNoInteractions(tracker, audit, transactionManager);
    }

    @ParameterizedTest
    @CsvSource({
        "1, 16, autoClose.reminderHours",
        "2.5, 16, autoClose.reminderHours",
        "8, 0, autoClose.closeHours",
        "8, 1.5, autoClose.closeHours",
        "25, 16, autoClose.closeHours"
    })
    void rejectsInvalidAutoCloseHoursWithMsgNewPi2_AC_019_2(String reminder, String close, String expectedField) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, new BigDecimal(reminder), new BigDecimal(close)),
                null,
                null,
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo(expectedField);
                            assertThat(err.code()).isEqualTo("MSG_NEW_PI_2");
                        }));
        verifyNoInteractions(tracker, audit, transactionManager);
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
                BigDecimal.valueOf(3));

        ProjectSettingsResponse result = service.updateSettings(PROJECT, turnOn);

        assertThat(result.autoClose().enabled()).isTrue();
        InOrder order = inOrder(tracker, transactionManager, repository, audit);
        order.verify(tracker).findProject("OPS");
        order.verify(transactionManager).getTransaction(any());
        order.verify(repository).lockProject(PROJECT);
        order.verify(audit).record(eq(AuditAction.TRACKER_CONFIGURATION_CHANGE), eq("PROJECT"), eq(PROJECT), any());
    }

    @Test
    void refusesTurningAutoCloseOnWhenProjectHasNoDoneStatus_AC_019_3() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(tracker.findProject("OPS"))
                .willReturn(TrackerProjectLookup.found("OPS", List.of(new TrackerStatus("1", "Open", false))));

        ProjectSettingsRequest turnOn = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(true, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, turnOn))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG_NEW_PI_5");
                    assertThat(e.getParams()).containsEntry("project_key", "OPS");
                });
        verifyNoInteractions(audit, transactionManager);
    }

    @ParameterizedTest
    @EnumSource(
            value = Outcome.class,
            names = {"NOT_FOUND", "DENIED", "UNAVAILABLE"})
    void answers503Msg06WhenJiraFailsWhileTurningAutoCloseOn_AC_019_4_W_E8(Outcome outcome) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        given(tracker.findProject("OPS")).willReturn(TrackerProjectLookup.failed(outcome));

        ProjectSettingsRequest turnOn = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(true, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                null,
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, turnOn))
                .isInstanceOf(ProjectTrackerUnavailableException.class);
        verifyNoInteractions(audit, transactionManager);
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
                BigDecimal.valueOf(3));

        service.updateSettings(PROJECT, changeHours);

        verifyNoInteractions(tracker);
    }

    @Test
    void rejectsDefaultResolverWhoIsNotAResolverOfProject_AC_020_2_W_E9() {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                NON_RESOLVER,
                null,
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo("defaultResolverId");
                            assertThat(err.code()).isEqualTo("MSG_NEW_PI_4");
                        }));
        verifyNoInteractions(tracker, audit, transactionManager);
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
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo("defaultResolverId");
                            assertThat(err.code()).isEqualTo("MSG_NEW_PI_4");
                        }));
        verifyNoInteractions(audit);
    }

    @ParameterizedTest
    @CsvSource({
        "-0.01, , , , needsUpdate.helpfulRate, helpfulRate, 0.00, 1.00",
        "1.01, , , , needsUpdate.helpfulRate, helpfulRate, 0.00, 1.00",
        "0.123, , , , needsUpdate.helpfulRate, helpfulRate, 0.00, 1.00",
        ", 0, , , needsUpdate.minRatings, minRatings, 1, 100",
        ", 101, , , needsUpdate.minRatings, minRatings, 1, 100",
        ", 2.5, , , needsUpdate.minRatings, minRatings, 1, 100",
        ", , 0, , needsUpdate.wrongMarks, wrongMarks, 1, 100",
        ", , 101, , needsUpdate.wrongMarks, wrongMarks, 1, 100",
        ", , , 0, needsUpdate.wrongDays, wrongDays, 1, 365",
        ", , , 366, needsUpdate.wrongDays, wrongDays, 1, 365",
        ", , , 10.5, needsUpdate.wrongDays, wrongDays, 1, 365"
    })
    void rejectsOutOfRangeNeedsUpdateFieldsWithMsgNewPi3_AC_021_2(
            String helpfulRate,
            String minRatings,
            String wrongMarks,
            String wrongDays,
            String field,
            String fieldName,
            String min,
            String max) {
        given(repository.findDetailByProjectId(PROJECT)).willReturn(Optional.of(defaultActiveDetail()));
        ProjectSettingsRequest request = new ProjectSettingsRequest(
                true,
                null,
                new ProjectSettingsRequest.AutoClose(false, BigDecimal.valueOf(8), BigDecimal.valueOf(16)),
                null,
                new ProjectSettingsRequest.NeedsUpdate(
                        decimal(helpfulRate), decimal(minRatings), decimal(wrongMarks), decimal(wrongDays)),
                BigDecimal.valueOf(3));

        assertThatThrownBy(() -> service.updateSettings(PROJECT, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, e -> assertThat(e.getErrors())
                        .anySatisfy(err -> {
                            assertThat(err.field()).isEqualTo(field);
                            assertThat(err.code()).isEqualTo("MSG_NEW_PI_3");
                            assertThat(err.params().get("field_name")).isEqualTo(fieldName);
                            assertThat(String.valueOf(err.params().get("min"))).isEqualTo(min);
                            assertThat(String.valueOf(err.params().get("max"))).isEqualTo(max);
                        }));
        verifyNoInteractions(tracker, audit, transactionManager);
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
                BigDecimal.valueOf(3));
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
