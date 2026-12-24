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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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
import vn.tsolve.ticket.entity.AiFillJob;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.repository.AiFillJobRepository;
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
    private final AiFillJobRepository jobs = mock(AiFillJobRepository.class);
    private final ImportPreviewService previewService = mock(ImportPreviewService.class);
    private final ProjectAccess projects = mock(ProjectAccess.class);
    private final AiFillJobQueue queue = mock(AiFillJobQueue.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private static final Instant NOW = Instant.parse("2026-12-13T18:00:00Z");
    private final AiFillServiceImpl service = new AiFillServiceImpl(
            previews,
            rows,
            jobs,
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
    void startMarksUpTo100RowsTakesLocksRecordsJobAndPublishesEvent_AC_018_1_AC_018_17() {
        List<ImportPreviewRow> eligible = needsSolutionRows(3);
        eligible(eligible);

        assertThat(service.start(PM, ID)).isSameAs(response);

        InOrder order = inOrder(previews, jobs);
        order.verify(previews).lockAiFillStart();
        order.verify(previews).lockByIdAndOwner(ID, PM);
        order.verify(jobs).findRunIds();
        ArgumentCaptor<Pageable> limit = ArgumentCaptor.forClass(Pageable.class);
        verify(rows).findAiFillEligible(eq(ID), limit.capture());
        assertThat(limit.getValue().getPageSize()).isEqualTo(100);
        assertThat(limit.getValue().getPageNumber()).isZero();
        assertThat(eligible).extracting(ImportPreviewRow::getAiFillStatus).containsOnly(AiFillRowStatus.DRAFTING);
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.RUNNING);
        assertThat(preview.getAiFillDone()).isZero();
        assertThat(preview.getAiFillTotal()).isEqualTo(3);
        ArgumentCaptor<AiFillJob> job = ArgumentCaptor.forClass(AiFillJob.class);
        verify(jobs).save(job.capture());
        assertThat(job.getValue().getRunId()).isEqualTo(preview.getAiFillRunId());
        assertThat(job.getValue().getUpdatedAt()).isEqualTo(NOW);
        verify(events).publishEvent(new AiFillServiceImpl.AiFillStarted(preview.getAiFillRunId()));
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

        verify(jobs).deleteRun(run);
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
    }

    static Stream<Consumer<AiFillServiceImplTest>> startsThatCannotApply() {
        return Stream.of(
                test -> test.givenFile(TicketSource.CSV),
                test -> test.givenFile(TicketSource.MANUAL),
                test -> test.eligible(List.of()),
                test -> test.preview.startAiFill(UUID.randomUUID(), 5));
    }

    private void givenFile(TicketSource source) {
        given(new ImportPreview(PM, PROJECT, source, ImportType.WITH_SOLUTION, "t.csv", Instant.EPOCH));
    }

    @ParameterizedTest
    @MethodSource("startsThatCannotApply")
    void startRejectsAFileWithSolutionsNoRowToDraftOrARunningFill_AC_018_2(Consumer<AiFillServiceImplTest> arrange) {
        List<ImportPreviewRow> eligible = needsSolutionRows(1);
        eligible(eligible);
        arrange.accept(this);
        AiFillStatus before = preview.getAiFillStatus();
        UUID run = preview.getAiFillRunId();

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG06");
        assertThat(preview.getAiFillStatus()).isEqualTo(before);
        assertThat(preview.getAiFillRunId()).isEqualTo(run);
        assertThat(eligible.get(0).getAiFillStatus()).isNull();
    }

    /** An earlier AI fill whose job has not ended, on another preview with two Drafting rows. */
    private ImportPreview earlierRun(boolean idleForAnHour) {
        ImportPreview other = ImportPreview.jira("other@company.vn", PROJECT, null, null, false, Instant.EPOCH);
        ReflectionTestUtils.setField(other, "id", 7L);
        UUID run = UUID.randomUUID();
        other.startAiFill(run, 2);
        when(previews.lockByAiFillRunId(run)).thenReturn(Optional.of(other));
        job(run, idleForAnHour);
        return other;
    }

    private void job(UUID run, boolean idleForAnHour) {
        when(jobs.findRunIds()).thenReturn(List.of(run));
        when(jobs.deleteIdleSince(run, NOW.minusSeconds(3600))).thenReturn(idleForAnHour ? 1 : 0);
        when(jobs.existsByRunId(run)).thenReturn(!idleForAnHour);
    }

    private void assertStartIsRejected() {
        List<ImportPreviewRow> eligible = needsSolutionRows(1);
        eligible(eligible);

        assertRejected(() -> service.start(PM, ID), BusinessRuleException.class, "MSG_NEW_IMPORT_2");
        assertThat(preview.isAiFillRunning()).isFalse();
        assertThat(eligible.get(0).getAiFillStatus()).isNull();
        verify(jobs, never()).save(any());
    }

    @Test
    void startRejectsWhileAnotherPreviewOfTheWorkspaceRuns_AC_018_17() {
        ImportPreview other = earlierRun(false);

        assertStartIsRejected();
        assertThat(other.isAiFillRunning()).isTrue();
    }

    static Stream<Consumer<AiFillServiceImplTest>> jobsNotEnded() {
        return Stream.of(
                // the job of a stopped run of this preview
                test -> {
                    UUID run = UUID.randomUUID();
                    test.preview.startAiFill(run, 2);
                    test.preview.finishAiFill(AiFillStatus.STOPPED);
                    when(test.previews.lockByAiFillRunId(run)).thenReturn(Optional.of(test.preview));
                    test.job(run, false);
                },
                // the job of a deleted preview
                test -> test.job(UUID.randomUUID(), false));
    }

    @ParameterizedTest
    @MethodSource("jobsNotEnded")
    void startRejectsWhileTheJobOfAStoppedOrDeletedRunHasNotEnded_AC_018_17(Consumer<AiFillServiceImplTest> arrange) {
        arrange.accept(this);

        assertStartIsRejected();
    }

    @Test
    void startLocksAndEndsARunWhoseJobMadeNoProgressForAnHour_AC_018_18() {
        ImportPreview other = earlierRun(true);
        List<ImportPreviewRow> drafting = needsSolutionRows(2);
        drafting.forEach(ImportPreviewRow::markDrafting);
        when(rows.findByIdPreviewIdAndAiFillStatus(7L, AiFillRowStatus.DRAFTING))
                .thenReturn(drafting);
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        InOrder order = inOrder(previews, jobs);
        order.verify(previews).lockByAiFillRunId(other.getAiFillRunId());
        order.verify(jobs).deleteIdleSince(any(), any());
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
    void startGoesOnWhenTheEarlierJobHasJustEnded_AC_018_17() {
        UUID run = UUID.randomUUID();
        job(run, false);
        when(jobs.existsByRunId(run)).thenReturn(false);
        eligible(needsSolutionRows(1));

        service.start(PM, ID);

        assertThat(preview.isAiFillRunning()).isTrue();
    }

    @ParameterizedTest
    @MethodSource("stuckProgressStates")
    void aRunWhoseJobWasLostOrIdleOverAnHourIsStopped_AC_018_10(Consumer<ImportPreview> progress) {
        List<ImportPreviewRow> drafting = stuckRun();
        progress.accept(preview);

        service.stopStuckRuns();

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(drafting).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
    }

    static Stream<Consumer<ImportPreview>> stuckProgressStates() {
        return Stream.of(p -> {}, p -> p.aiFillRowDone(NOW.minusSeconds(3601)));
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
