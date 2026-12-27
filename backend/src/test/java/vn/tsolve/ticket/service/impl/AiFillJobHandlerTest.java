package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.ai.dto.BatchDraft;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SensitiveFinding;
import vn.tsolve.ai.dto.SensitiveKind;
import vn.tsolve.ai.dto.SolutionSection;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.BatchProgress;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.entity.IssueComment;
import vn.tsolve.ticket.entity.PreviewRowStatus;
import vn.tsolve.ticket.repository.AiFillJobRepository;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;

@ExtendWith(OutputCaptureExtension.class)
class AiFillJobHandlerTest {

    private static final long ID = 42L;
    private static final UUID RUN = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-13T03:00:00Z");
    private static final BatchDraft FAILED = new BatchDraft(BatchDraft.Status.FAILED, null, null);

    private final ImportPreviewRepository previews = mock(ImportPreviewRepository.class);
    private final ImportPreviewRowRepository rows = mock(ImportPreviewRowRepository.class);
    private final AiFillJobRepository jobs = mock(AiFillJobRepository.class);
    private final SolutionAiService ai = mock(SolutionAiService.class);
    private final AiFillJobHandler handler = new AiFillJobHandler(
            previews, rows, jobs, ai, Clock.fixed(NOW, ZoneOffset.UTC), mock(PlatformTransactionManager.class));

    private final ImportPreview preview =
            ImportPreview.jira("pm@company.vn", new UUID(0, 1), null, null, false, Instant.EPOCH);
    private final List<ImportPreviewRow> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(preview, "id", ID);
        when(previews.lockByAiFillRunId(any()))
                .thenAnswer(call -> Optional.of(preview).filter(p -> p.isAiFillRun(call.getArgument(0))));
        when(rows.findByIdPreviewIdAndAiFillStatus(ID, AiFillRowStatus.DRAFTING))
                .thenAnswer(call -> stored.stream()
                        .filter(r -> r.getAiFillStatus() == AiFillRowStatus.DRAFTING)
                        .toList());
        when(rows.findById(any())).thenAnswer(call -> stored.stream()
                .filter(r -> r.getId().equals(call.getArgument(0)))
                .findFirst());
    }

    private static ImportPreviewRow issue(int rowNo, IssueComment... comments) {
        return ImportPreviewRow.jiraIssue(
                ID,
                rowNo,
                new ImportPreviewRow.Values(
                        "T-" + rowNo, "Title " + rowNo, "Text " + rowNo, null, null, null, null, null, null, null),
                null,
                List.of(comments));
    }

    private void running(ImportPreviewRow... drafting) {
        stored.addAll(List.of(drafting));
        stored.forEach(ImportPreviewRow::markDrafting);
        preview.startAiFill(RUN, drafting.length);
    }

    private ImportPreviewRow row(int rowNo) {
        return stored.stream().filter(r -> r.getRowNo() == rowNo).findFirst().orElseThrow();
    }

    private static BatchDraft drafted(String symptoms, String rootCause, String steps, SensitiveFinding... findings) {
        return new BatchDraft(
                BatchDraft.Status.DRAFTED,
                new SolutionSections(symptoms, rootCause, steps, "", ""),
                new ScanResult(List.of(findings), true));
    }

    /** {@code ai} as its contract says: one call per issue in order, until the progress answers stop. */
    private List<Boolean> aiAnswers(BatchDraft... drafts) {
        return aiAnswers(() -> {}, drafts);
    }

    private List<Boolean> aiAnswers(Runnable whileDraftingTheSecond, BatchDraft... drafts) {
        List<Boolean> goOn = new ArrayList<>();
        when(ai.draftBatch(anyList(), any())).thenAnswer(call -> {
            int total = call.<List<IssueContent>>getArgument(0).size();
            BatchProgress progress = call.getArgument(1);
            for (int i = 0; i < total; i++) {
                if (i == 1) {
                    whileDraftingTheSecond.run();
                }
                goOn.add(progress.onIssueDone(i, i + 1, total, drafts[i]));
                if (!goOn.get(i)) {
                    break;
                }
            }
            return List.of();
        });
        return goOn;
    }

    @Test
    void handlesTheJobTypeThatStartQueues_AC_018_1() {
        assertThat(handler.handlerType()).isEqualTo(AiFillJobQueue.JOB_TYPE);
    }

    @Test
    void theJobCountsUntilItsLastRowIsDone_AC_018_17() {
        running(issue(1), issue(2));
        aiAnswers(() -> verify(jobs, never()).deleteRun(any()), FAILED, FAILED);

        handler.execute(RUN);

        verify(jobs, times(2)).touch(RUN, NOW);
        verify(jobs).deleteRun(RUN);
    }

    @Test
    void theJobNoLongerCountsAfterAStopOrAnError_AC_018_17() {
        running(issue(1), issue(2));
        aiAnswers(() -> preview.finishAiFill(AiFillStatus.STOPPED), FAILED, FAILED);
        handler.execute(RUN);
        // the second row was not stored
        verify(jobs).touch(RUN, NOW);
        verify(jobs).deleteRun(RUN);

        when(ai.draftBatch(anyList(), any())).thenThrow(new IllegalStateException("down"));
        UUID failing = UUID.randomUUID();
        preview.startAiFill(failing, 1);
        handler.execute(failing);
        verify(jobs).deleteRun(failing);
    }

    @Test
    void aJobThatCannotBeRemovedStillEndsItsRun_AC_018_18(CapturedOutput output) {
        running(issue(1));
        aiAnswers(FAILED);
        when(jobs.deleteRun(RUN)).thenThrow(new IllegalStateException("SECRET"));

        handler.execute(RUN);

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.DONE);
        assertThat(output).contains("IllegalStateException").doesNotContain("SECRET");
    }

    static Stream<Arguments> rowsSent() {
        ImportPreviewRow csv = new ImportPreviewRow(
                ID,
                1,
                new ImportPreviewRow.Values("T-1", "Title 1", null, null, null, null, null, null, null, null),
                List.of(),
                ImportType.WITHOUT_SOLUTION);
        ImportPreviewRow commented = issue(
                3,
                new IssueComment("b", Instant.parse("2026-10-02T00:00:00Z"), "newer"),
                new IssueComment("a", Instant.parse("2026-10-01T00:00:00Z"), "older"));
        return Stream.of(
                Arguments.of(
                        List.of(commented, issue(1)),
                        List.of(
                                new IssueContent("Title 1", "Text 1", List.of()),
                                new IssueContent("Title 3", "Text 3", List.of("older", "newer")))),
                Arguments.of(List.of(csv), List.of(new IssueContent("Title 1", null, List.of()))));
    }

    @ParameterizedTest
    @MethodSource("rowsSent")
    void sendsTheRowsByRowNumberWithTheirCommentsOldestFirst_AC_018_4(
            List<ImportPreviewRow> drafting, List<IssueContent> expected) {
        running(drafting.toArray(ImportPreviewRow[]::new));
        aiAnswers(FAILED, FAILED);

        handler.execute(RUN);

        ArgumentCaptor<List<IssueContent>> sent = ArgumentCaptor.captor();
        verify(ai).draftBatch(sent.capture(), any());
        assertThat(sent.getValue()).containsExactlyElementsOf(expected);
    }

    @Test
    void leavesOutTheAutomaticComments_AC_004_6_BUG_676() {
        running(
                issue(1, new IssueComment("T-Solve", NOW, "T-Solve suggestion: restart", true)),
                issue(
                        2,
                        new IssueComment("Lan", NOW, "Replaced the cable"),
                        new IssueComment("T-Solve", NOW.plusSeconds(1), "Reminder", true)));
        aiAnswers(FAILED, FAILED);

        handler.execute(RUN);

        ArgumentCaptor<List<IssueContent>> sent = ArgumentCaptor.captor();
        verify(ai).draftBatch(sent.capture(), any());
        assertThat(sent.getValue())
                .containsExactly(
                        new IssueContent("Title 1", "Text 1", List.of()),
                        new IssueContent("Title 2", "Text 2", List.of("Replaced the cable")));
    }

    @Test
    void storesADraftWithItsFindings_AC_018_5() {
        running(issue(1));
        aiAnswers(drafted(
                " slow ",
                "Expired cert",
                "Renew it",
                new SensitiveFinding(
                        SensitiveKind.PASSWORD,
                        SensitiveFinding.Source.PATTERN,
                        SolutionSection.RESOLUTION_STEPS,
                        "pa•••",
                        "password")));

        handler.execute(RUN);

        ImportPreviewRow row = row(1);
        assertThat(row.getStatus()).isEqualTo(PreviewRowStatus.VALID);
        assertThat(row.isAiDrafted()).isTrue();
        assertThat(row.isOpened()).isFalse();
        assertThat(row.getAiFillStatus()).isNull();
        assertThat(row.getAiChecked()).isTrue();
        assertThat(row.getValues().symptoms()).isEqualTo("slow");
        assertThat(row.getValues().workaround()).isNull();
        assertThat(row.getAiFindings())
                .containsExactly(new AiFinding("PASSWORD", "RESOLUTION_STEPS", "pa•••", "password"));
        assertThat(preview.getAiFillDone()).isEqualTo(1);
        assertThat(preview.getAiFillUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void aFailedDraftMarksTheRowAndGoesOn_AC_018_6_AC_018_10() {
        running(issue(1), issue(2));
        List<Boolean> goOn = aiAnswers(FAILED, drafted("s", "c", "r"));

        handler.execute(RUN);

        assertThat(row(1).getAiFillStatus()).isEqualTo(AiFillRowStatus.FAILED);
        assertThat(row(1).getStatus()).isEqualTo(PreviewRowStatus.NEEDS_SOLUTION);
        assertThat(row(1).getValues().rootCause()).isNull();
        assertThat(row(2).isAiDrafted()).isTrue();
        assertThat(goOn).containsExactly(true, true);
        assertThat(preview.getAiFillDone()).isEqualTo(2);
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.DONE);
    }

    @Test
    void discardsTheDraftOfARowFilledRemovedOrPublishedMeanwhile_AC_018_7() {
        running(issue(1), issue(2), issue(3), issue(4));
        BatchDraft draft = drafted("ai", "ai", "ai");
        aiAnswers(
                () -> {
                    row(2).fillSolution("pm", "pm", "pm", null, null);
                    row(3).remove();
                    stored.remove(row(4));
                },
                draft,
                draft,
                draft,
                draft);

        handler.execute(RUN);

        assertThat(row(1).isAiDrafted()).isTrue();
        assertThat(row(2).getValues().rootCause()).isEqualTo("pm");
        assertThat(row(2).isAiDrafted()).isFalse();
        assertThat(row(3).getStatus()).isEqualTo(PreviewRowStatus.REMOVED);
        assertThat(row(3).getValues().rootCause()).isNull();
        // the Removed row does not make the run incomplete, and keeps no "Drafting…" tag
        assertThat(row(3).getAiFillStatus()).isNull();
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.DONE);
        assertThat(preview.getAiFillDone()).isEqualTo(4);
    }

    @Test
    void aStoppedRunAnswersStopAndStoresNothingMore_AC_018_8() {
        running(issue(1), issue(2), issue(3));
        BatchDraft draft = drafted("s", "c", "r");
        List<Boolean> goOn =
                aiAnswers(() -> AiFillServiceImpl.end(preview, rows, AiFillStatus.STOPPED), draft, draft, draft);

        handler.execute(RUN);

        assertThat(goOn).containsExactly(true, false);
        assertThat(row(1).isAiDrafted()).isTrue();
        assertThat(row(2).isAiDrafted()).isFalse();
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(preview.getAiFillDone()).isEqualTo(1);
    }

    @Test
    void aRunReplacedByANewerOneStoresNothingMore_AC_018_9() {
        running(issue(1), issue(2));
        BatchDraft draft = drafted("s", "c", "r");
        UUID newer = UUID.randomUUID();
        List<Boolean> goOn = aiAnswers(() -> preview.startAiFill(newer, 1), draft, draft);

        handler.execute(RUN);

        assertThat(goOn).containsExactly(true, false);
        assertThat(row(2).isDrafting()).isTrue();
        assertThat(preview.isAiFillRun(newer)).isTrue();
        assertThat(preview.isAiFillRunning()).isTrue();
        assertThat(preview.getAiFillDone()).isZero();
    }

    @Test
    void aDeletedPreviewStopsTheJob_AC_018_9() {
        running(issue(1), issue(2));
        BatchDraft draft = drafted("s", "c", "r");
        List<Boolean> goOn =
                aiAnswers(() -> when(previews.lockByAiFillRunId(RUN)).thenReturn(Optional.empty()), draft, draft);

        handler.execute(RUN);

        assertThat(goOn).containsExactly(true, false);
        assertThat(row(2).isAiDrafted()).isFalse();
    }

    @Test
    void aJobOfARunThatHasEndedDoesNotCallAi_AC_018_9() {
        running(issue(1));
        preview.finishAiFill(AiFillStatus.STOPPED);

        handler.execute(RUN);
        handler.execute(UUID.randomUUID());

        verifyNoInteractions(ai);
        // else the job would block the Workspace for an hour (AC-018.17)
        verify(jobs).deleteRun(RUN);
    }

    @Test
    void aSecondDeliveryAfterARestartStopsTheRunWithoutDraftingAgain_AC_018_10(CapturedOutput output) {
        running(issue(1), issue(2));
        preview.aiFillPickedUp(NOW.minusSeconds(60));

        handler.execute(RUN);

        verifyNoInteractions(ai);
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(stored).extracting(ImportPreviewRow::getAiFillStatus).containsOnlyNulls();
        assertThat(output).contains("WARN").contains("preview 42");
        // the first delivery may still be drafting; it, or the idle rule (AC-018.18), removes the job
        verify(jobs, never()).deleteRun(any());
    }

    @Test
    void aSecondDeliveryKeepsTheJobOfAStoppedRunThatWasPickedUp_AC_018_17_BUG_525() {
        running(issue(1));
        preview.aiFillPickedUp(NOW.minusSeconds(60));
        preview.finishAiFill(AiFillStatus.STOPPED);

        handler.execute(RUN);

        verifyNoInteractions(ai);
        verify(jobs, never()).deleteRun(any());
    }

    @Test
    void anUnexpectedErrorStopsTheRunAndLogsOnlyTheIdAndTheClass_AC_018_10_AC_018_11(CapturedOutput output) {
        running(issue(1), issue(2));
        aiAnswers(
                () -> {
                    throw new IllegalStateException("Failing row contains (Title 2, secret-draft)");
                },
                drafted(
                        "secret-draft",
                        "secret-cause",
                        "secret-steps",
                        new SensitiveFinding(
                                SensitiveKind.OTHER,
                                SensitiveFinding.Source.AI,
                                SolutionSection.SYMPTOMS,
                                "secret-excerpt",
                                "secret-label")),
                FAILED);

        assertThatCode(() -> handler.execute(RUN)).doesNotThrowAnyException();

        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        assertThat(row(1).isAiDrafted()).isTrue();
        assertThat(row(2).getAiFillStatus()).isNull();
        assertThat(output)
                .contains("WARN")
                .contains("preview 42: IllegalStateException")
                .doesNotContain("Title", "Text 1", "secret");
    }

    @Test
    void aRunThatCannotEvenBeStoppedLogsNoRowText_AC_018_11(CapturedOutput output) {
        running(issue(1));
        when(previews.lockByAiFillRunId(RUN)).thenThrow(new IllegalStateException("secret row"));

        assertThatCode(() -> handler.execute(RUN)).doesNotThrowAnyException();

        assertThat(output).contains("IllegalStateException").doesNotContain("secret");
    }

    @Test
    void anIncompleteBatchEndsStoppedAndClearsRemainingDraftingRows_AC_018_10() {
        running(issue(1), issue(2));
        when(ai.draftBatch(anyList(), any())).thenAnswer(call -> {
            BatchProgress progress = call.getArgument(1);
            progress.onIssueDone(0, 1, 2, drafted("s", "c", "r"));
            return List.of();
        });

        handler.execute(RUN);

        assertThat(row(1).isAiDrafted()).isTrue();
        assertThat(row(2).getAiFillStatus()).isNull();
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.STOPPED);
        verify(jobs).deleteRun(RUN);
    }
}
