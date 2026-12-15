package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.ImportPreviewService;
import vn.tsolve.ticket.service.ProjectAccess;

class AiFillServiceImplTest {

    private static final String PM = "pm@company.vn";
    private static final long ID = 42L;
    private static final UUID PROJECT = new UUID(0, 1);
    private static final ImportPreviewRow.Values ISSUE =
            new ImportPreviewRow.Values("T-1", "VPN fails", null, null, null, null, null, null, null, null);

    private final ImportPreviewRepository previews = mock(ImportPreviewRepository.class);
    private final ImportPreviewRowRepository rows = mock(ImportPreviewRowRepository.class);
    private final ImportPreviewService previewService = mock(ImportPreviewService.class);
    private final ProjectAccess projects = mock(ProjectAccess.class);
    private final AiFillJobQueue queue = mock(AiFillJobQueue.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private static final Instant NOW = Instant.parse("2026-12-13T18:00:00Z");
    private final AiFillServiceImpl service = new AiFillServiceImpl(
            previews,
            rows,
            previewService,
            projects,
            queue,
            events,
            Clock.fixed(NOW, ZoneOffset.UTC),
            mock(PlatformTransactionManager.class));

    private final ImportPreviewResponse response = mock(ImportPreviewResponse.class);
    private ImportPreview preview;

    @BeforeEach
    void setUp() {
        given(ImportPreview.jira(PM, PROJECT, null, null, false, Instant.EPOCH));
        when(projects.managesActive(PM, PROJECT)).thenReturn(true);
        when(previewService.preview(PM, ID)).thenReturn(response);
    }

    private void given(ImportPreview given) {
        preview = given;
        ReflectionTestUtils.setField(preview, "id", ID);
        when(previews.lockByIdAndOwner(ID, PM)).thenReturn(Optional.of(preview));
    }

    private static List<ImportPreviewRow> needsSolutionRows(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(n -> ImportPreviewRow.jiraIssue(ID, n, ISSUE, null, List.of()))
                .toList();
    }

    private void eligible(List<ImportPreviewRow> eligible) {
        when(rows.findAiFillEligible(eq(ID), any())).thenReturn(eligible);
    }

    private void assertRejected(Runnable call, Class<? extends CodedException> type, String code) {
        CodedException e = catchThrowableOfType(call::run, CodedException.class);
        assertThat(e).isInstanceOf(type);
        assertThat(e.getCode()).isEqualTo(code);
        verifyNoInteractions(events, queue);
    }

    @Test
    void startMarksTheRowsDraftingAndRunsTheFill_AC_018_1() {
        List<ImportPreviewRow> eligible = needsSolutionRows(3);
        eligible(eligible);

        assertThat(service.start(PM, ID)).isSameAs(response);

        assertThat(eligible).extracting(ImportPreviewRow::getAiFillStatus).containsOnly(AiFillRowStatus.DRAFTING);
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.RUNNING);
        assertThat(preview.getAiFillDone()).isZero();
        assertThat(preview.getAiFillTotal()).isEqualTo(3);
        verify(events).publishEvent(new AiFillServiceImpl.AiFillStarted(preview.getAiFillRunId()));
    }

    @Test
    void startTakesAtMostOneHundredRows_AC_018_1() {
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        ArgumentCaptor<Pageable> limit = ArgumentCaptor.forClass(Pageable.class);
        verify(rows).findAiFillEligible(eq(ID), limit.capture());
        assertThat(limit.getValue().getPageSize()).isEqualTo(100);
        assertThat(limit.getValue().getPageNumber()).isZero();
    }

    @Test
    void theJobIsQueuedWithTheRunIdOnceTheStartIsCommitted_AC_018_1() {
        UUID run = UUID.randomUUID();

        service.queueJob(new AiFillServiceImpl.AiFillStarted(run));

        verify(queue).enqueue(run);
        verify(previews, never()).lockByAiFillRunId(any());
    }

    @Test
    void aRunThatCannotBeQueuedIsStopped_AC_018_10() {
        List<ImportPreviewRow> drafting = needsSolutionRows(2);
        eligible(drafting);
        service.start(PM, ID);
        UUID run = preview.getAiFillRunId();
        when(previews.lockByAiFillRunId(run)).thenReturn(Optional.of(preview));
        when(rows.findByIdPreviewIdAndAiFillStatus(ID, AiFillRowStatus.DRAFTING))
                .thenReturn(drafting);
        doThrow(new IllegalStateException("no queue")).when(queue).enqueue(run);

        service.queueJob(new AiFillServiceImpl.AiFillStarted(run));

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CSV", "MANUAL"})
    void startRejectsAFileWithSolutionsAndAManualEntry_AC_018_2(TicketSource source) {
        given(new ImportPreview(PM, PROJECT, source, ImportType.WITH_SOLUTION, "t.csv", Instant.EPOCH));
        eligible(needsSolutionRows(1));

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG06");
        assertThat(preview.getAiFillStatus()).isNull();
    }

    @Test
    void startRejectsAPreviewWithNoRowToDraft_AC_018_2() {
        eligible(List.of());

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG06");
        assertThat(preview.getAiFillStatus()).isNull();
    }

    @Test
    void startRejectsARunningFill_AC_018_2() {
        UUID run = UUID.randomUUID();
        preview.startAiFill(run, 5);
        List<ImportPreviewRow> eligible = needsSolutionRows(1);
        eligible(eligible);

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG06");
        assertThat(preview.isAiFillRun(run)).isTrue();
        assertThat(eligible.get(0).getAiFillStatus()).isNull();
    }

    /** The AI fill of another preview of the Workspace, with two Drafting rows. */
    private ImportPreview otherRun(Instant progressAt) {
        ImportPreview other = ImportPreview.jira("other@company.vn", PROJECT, null, null, false, Instant.EPOCH);
        ReflectionTestUtils.setField(other, "id", 7L);
        UUID run = UUID.randomUUID();
        other.startAiFill(run, 2);
        if (progressAt != null) {
            other.aiFillPickedUp(progressAt);
        }
        when(previews.findOtherAiFillRuns(ID)).thenReturn(List.of(run));
        when(previews.lockByAiFillRunId(run)).thenReturn(Optional.of(other));
        return other;
    }

    static List<Instant> progressThatStillBlocks() {
        // null: queued, no job picked it up yet
        return Arrays.asList(null, NOW, NOW.minusSeconds(3600));
    }

    @ParameterizedTest
    @MethodSource("progressThatStillBlocks")
    void startRejectsWhileAnotherPreviewOfTheWorkspaceRuns_AC_018_17(Instant progressAt) {
        ImportPreview other = otherRun(progressAt);
        List<ImportPreviewRow> eligible = needsSolutionRows(1);
        eligible(eligible);

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG_NEW_IMPORT_2");
        assertThat(preview.getAiFillStatus()).isNull();
        assertThat(eligible.get(0).getAiFillStatus()).isNull();
        assertThat(other.isAiFillRunning()).isTrue();
    }

    @Test
    void startTakesTheWorkspaceLockBeforeThePreviewLock_AC_018_17() {
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        // the other way round two starts could wait for each other
        InOrder order = inOrder(previews);
        order.verify(previews).lockAiFillStart();
        order.verify(previews).lockByIdAndOwner(ID, PM);
        order.verify(previews).findOtherAiFillRuns(ID);
    }

    @Test
    void startGoesOnWhenTheOtherRunHasJustEnded_AC_018_17() {
        otherRun(NOW).finishAiFill(AiFillStatus.DONE);
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        assertThat(preview.isAiFillRunning()).isTrue();
    }

    @Test
    void startEndsAnotherRunWithoutProgressForAnHour_AC_018_18() {
        ImportPreview other = otherRun(NOW.minusSeconds(3601));
        List<ImportPreviewRow> drafting = needsSolutionRows(2);
        drafting.forEach(ImportPreviewRow::markDrafting);
        when(rows.findByIdPreviewIdAndAiFillStatus(7L, AiFillRowStatus.DRAFTING))
                .thenReturn(drafting);
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        assertThat(other.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
        assertThat(preview.isAiFillRunning()).isTrue();
    }

    @Test
    void startAndStopOfAPreviewThatIsNotTheCallersAreNotFound_AC_018_3() {
        // without a code the global handler answers MSG04
        when(previews.lockByIdAndOwner(ID, "other@company.vn")).thenReturn(Optional.empty());

        assertRejected(() -> service.start("other@company.vn", ID), NotFoundException.class, null);
        assertRejected(() -> service.stop("other@company.vn", ID), NotFoundException.class, null);
    }

    @Test
    void startAndStopNeedAnActiveProjectTheCallerManages_AC_018_3() {
        when(projects.managesActive(PM, PROJECT)).thenReturn(false);
        eligible(needsSolutionRows(1));

        assertRejected(() -> service.start(PM, ID), ProjectAccessDeniedException.class, "MSG08");
        assertThat(preview.getAiFillStatus()).isNull();

        preview.startAiFill(UUID.randomUUID(), 1);
        assertRejected(() -> service.stop(PM, ID), ProjectAccessDeniedException.class, "MSG08");
        assertThat(preview.isAiFillRunning()).isTrue();
    }

    @Test
    void stopClearsTheDraftingMarks_AC_018_8() {
        preview.startAiFill(UUID.randomUUID(), 2);
        List<ImportPreviewRow> drafting = needsSolutionRows(2);
        drafting.forEach(ImportPreviewRow::markDrafting);
        when(rows.findByIdPreviewIdAndAiFillStatus(ID, AiFillRowStatus.DRAFTING))
                .thenReturn(drafting);

        assertThat(service.stop(PM, ID)).isSameAs(response);

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
    }

    @Test
    void stopRejectsAFillThatIsNotRunning_AC_018_8() {
        assertRejected(() -> service.stop(PM, ID), BusinessRuleException.class, "MSG06");

        preview.startAiFill(UUID.randomUUID(), 1);
        preview.finishAiFill(AiFillStatus.DONE);
        assertRejected(() -> service.stop(PM, ID), BusinessRuleException.class, "MSG06");
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.DONE);
    }

    /** A run with two Drafting rows that the daily cleanup found without progress. */
    private List<ImportPreviewRow> stuckRun() {
        UUID run = UUID.randomUUID();
        preview.startAiFill(run, 2);
        List<ImportPreviewRow> drafting = needsSolutionRows(2);
        drafting.forEach(ImportPreviewRow::markDrafting);
        when(rows.findByIdPreviewIdAndAiFillStatus(ID, AiFillRowStatus.DRAFTING))
                .thenReturn(drafting);
        when(previews.findStuckAiFillRuns(NOW.minusSeconds(3600))).thenReturn(List.of(run));
        when(previews.lockByAiFillRunId(run)).thenReturn(Optional.of(preview));
        return drafting;
    }

    @Test
    void aRunWhoseJobWasLostIsStopped_AC_018_10() {
        List<ImportPreviewRow> drafting = stuckRun();

        service.stopStuckRuns();

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
    }

    @Test
    void aRunThatWentOnWhileTheCleanupWaitedIsKept_AC_018_10() {
        stuckRun();
        preview.aiFillRowDone(NOW);

        service.stopStuckRuns();

        assertThat(preview.isAiFillRunning()).isTrue();
    }

    @Test
    void oneStuckRunThatCannotBeStoppedDoesNotKeepTheNext_AC_018_10() {
        stuckRun();
        UUID broken = UUID.randomUUID();
        when(previews.findStuckAiFillRuns(NOW.minusSeconds(3600)))
                .thenReturn(List.of(broken, preview.getAiFillRunId()));
        when(previews.lockByAiFillRunId(broken)).thenThrow(new IllegalStateException("lock timeout"));

        service.stopStuckRuns();

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
    }
}
