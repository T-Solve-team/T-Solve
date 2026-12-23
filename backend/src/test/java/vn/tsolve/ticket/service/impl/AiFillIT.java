package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.ai.dto.BatchDraft;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.ScanResult;
import vn.tsolve.ai.dto.SensitiveFinding;
import vn.tsolve.ai.dto.SensitiveKind;
import vn.tsolve.ai.dto.SolutionSection;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.BatchProgress;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.ticket.TicketTestDatabase;
import vn.tsolve.ticket.dto.AiFillState;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.PreviewRowStatus;
import vn.tsolve.ticket.repository.AiFillJobRepository;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.AiFillService;
import vn.tsolve.ticket.service.ImportPreviewService;

/** AI fill state as the database stores it (changeset 084, STORY-018). Same configuration as the other ticket ITs. */
@SpringBootTest
@AutoConfigureMockMvc
@ImportTestcontainers(TicketTestDatabase.class)
@TestPropertySource(
        properties = {
            "tsolve.stub.projects=11111111-1111-1111-1111-111111111111:00000000-0000-0000-0000-000000000001",
            "tsolve.cors.allowed-origins=http://localhost:5173",
            "server.port=0",
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
class AiFillIT {
    private static final UUID PROJECT = new UUID(0, 1);
    private static final String MANAGER = "11111111-1111-1111-1111-111111111111";
    private static final ImportPreviewRow.Values ISSUE = new ImportPreviewRow.Values(
            "ITSUP-7", "VPN fails", "After the update", null, "2026-10-01", null, null, null, null, null);
    private static final AiFinding FINDING = new AiFinding("PASSWORD", "RESOLUTION_STEPS", "pass•••", "password");
    private static final BatchDraft DRAFT = new BatchDraft(
            BatchDraft.Status.DRAFTED,
            new SolutionSections("slow", "Expired cert", "Renew it", "", ""),
            new ScanResult(
                    List.of(new SensitiveFinding(
                            SensitiveKind.PASSWORD,
                            SensitiveFinding.Source.PATTERN,
                            SolutionSection.RESOLUTION_STEPS,
                            "pass•••",
                            "password")),
                    true));

    @MockBean
    private AuditService audit;

    @MockBean
    private AiFillJobQueue queue;

    @Autowired
    private ImportPreviewRepository previews;

    @Autowired
    private ImportPreviewRowRepository rows;

    @Autowired
    private AiFillJobRepository jobs;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AiFillService aiFills;

    @Autowired
    private ImportPreviewService previewService;

    @Autowired
    private PlatformTransactionManager transactions;

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("delete from import_preview");
        jdbc.execute("delete from ai_fill_job");
    }

    private ImportPreview savedPreviewWithDraftedRow() {
        ImportPreview preview =
                previews.save(ImportPreview.jira("ai-pm@example.test", PROJECT, null, null, false, Instant.now()));
        preview.startAiFill(UUID.randomUUID(), 2);
        preview.aiFillRowDone(Instant.parse("2026-12-12T03:00:00Z"));
        previews.save(preview);

        ImportPreviewRow drafted = ImportPreviewRow.jiraIssue(preview.getId(), 1, ISSUE, null, List.of());
        drafted.markDrafting();
        drafted.storeAiDraft(
                new ImportPreviewRow.Sections(null, "Expired cert", "Renew it", null, null), List.of(FINDING), false);
        ImportPreviewRow drafting = ImportPreviewRow.jiraIssue(preview.getId(), 2, ISSUE, null, List.of());
        drafting.markDrafting();
        rows.saveAll(List.of(drafted, drafting));
        return preview;
    }

    @Test
    void storesTheAiFillStateAndTheRowMarks_AC_018_14() {
        ImportPreview saved = savedPreviewWithDraftedRow();

        ImportPreview preview = previews.findById(saved.getId()).orElseThrow();
        assertThat(preview.getAiFillStatus()).isEqualTo(AiFillStatus.RUNNING);
        assertThat(preview.getAiFillDone()).isEqualTo(1);
        assertThat(preview.getAiFillTotal()).isEqualTo(2);
        assertThat(preview.getAiFillUpdatedAt()).isEqualTo(Instant.parse("2026-12-12T03:00:00Z"));

        ImportPreviewRow drafted =
                rows.findById(new ImportPreviewRow.Id(saved.getId(), 1)).orElseThrow();
        assertThat(drafted.isAiDrafted()).isTrue();
        assertThat(drafted.isOpened()).isFalse();
        assertThat(drafted.getAiChecked()).isFalse();
        assertThat(drafted.getAiFindings()).containsExactly(FINDING);
        ImportPreviewRow drafting =
                rows.findById(new ImportPreviewRow.Id(saved.getId(), 2)).orElseThrow();
        assertThat(drafting.getAiFillStatus()).isEqualTo(AiFillRowStatus.DRAFTING);
        assertThat(drafting.getAiFindings()).isEmpty();
    }

    @Test
    void deletingThePreviewDeletesItsAiFillStateAndFindings_AC_018_16() {
        ImportPreview saved = savedPreviewWithDraftedRow();

        previews.deleteById(saved.getId());

        assertThat(jdbc.queryForObject(
                        "select count(*) from import_preview_row where preview_id = ?", Long.class, saved.getId()))
                .isZero();
        assertThat(previews.findById(saved.getId())).isEmpty();
    }

    @Test
    void existingRowsGetNoAiMarks_AC_018_14() {
        ImportPreview preview =
                previews.save(ImportPreview.jira("ai-pm@example.test", PROJECT, null, null, false, Instant.now()));
        jdbc.update(
                "insert into import_preview_row (preview_id, row_no, status, errors, comments, has_security_level)"
                        + " values (?, 1, 'NEEDS_SOLUTION', '[]', '[]', false)",
                preview.getId());

        ImportPreviewRow row =
                rows.findById(new ImportPreviewRow.Id(preview.getId(), 1)).orElseThrow();
        assertThat(row.getAiFillStatus()).isNull();
        assertThat(row.isAiDrafted()).isFalse();
        assertThat(row.isOpened()).isFalse();
        assertThat(row.getAiFindings()).isEmpty();
        assertThat(previews.findById(preview.getId()).orElseThrow().getAiFillStatus())
                .isNull();
    }

    private static ImportPreviewRow row(ImportPreview preview, int rowNo) {
        return ImportPreviewRow.jiraIssue(preview.getId(), rowNo, ISSUE, null, List.of());
    }

    /** Rows 1 to 6: plain, Drafting, AI drafted but incomplete, "AI could not draft", Removed, plain. */
    private ImportPreview savedPreviewWithEveryKindOfRow() {
        ImportPreview preview = previews.save(ImportPreview.jira(MANAGER, PROJECT, null, null, false, Instant.now()));
        ImportPreviewRow drafting = row(preview, 2);
        drafting.markDrafting();
        ImportPreviewRow drafted = row(preview, 3);
        drafted.storeAiDraft(new ImportPreviewRow.Sections("slow", null, null, null, null), List.of(FINDING), true);
        ImportPreviewRow failed = row(preview, 4);
        failed.markAiFailed();
        ImportPreviewRow removed = row(preview, 5);
        removed.storeAiDraft(new ImportPreviewRow.Sections(null, "a", "b", null, null), List.of(), true);
        removed.remove();
        rows.saveAll(List.of(row(preview, 6), removed, failed, drafted, drafting, row(preview, 1)));
        return preview;
    }

    @Test
    void theNextRunTakesTheFirstNeedsSolutionRowsByRowNumber_AC_018_1() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        assertThat(rows.findAiFillEligible(preview.getId(), PageRequest.of(0, 100)))
                .extracting(ImportPreviewRow::getRowNo)
                .containsExactly(1, 4, 6);
        assertThat(rows.findAiFillEligible(preview.getId(), PageRequest.of(0, 2)))
                .extracting(ImportPreviewRow::getRowNo)
                .containsExactly(1, 4);
    }

    @Test
    void openingAnAiDraftedRowLowersTheNotOpenedCount_AC_018_13_AC_018_14() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        ImportPreviewResponse before = previewService.preview(MANAGER, preview.getId());
        assertThat(before.aiFill()).isNull();
        assertThat(before.aiFillEligibleCount()).isEqualTo(3);
        assertThat(before.aiDraftedNotOpenedCount()).isEqualTo(1);

        previewService.row(MANAGER, preview.getId(), 3);

        assertThat(previewService.preview(MANAGER, preview.getId()).aiDraftedNotOpenedCount())
                .isZero();
    }

    @Test
    void startAnswersRunningAndAJobThatCannotBeQueuedStopsTheRun_AC_018_1_AC_018_10() {
        ImportPreview preview = savedPreviewWithEveryKindOfRow();

        doThrow(new IllegalStateException("no queue")).when(queue).enqueue(any());
        ImportPreviewResponse started = aiFills.start(MANAGER, preview.getId());

        assertThat(started.aiFill()).isEqualTo(new AiFillState(AiFillStatus.RUNNING, 0, 3));
        assertThat(started.aiFillEligibleCount()).isZero();
        assertThat(previews.findById(preview.getId()).orElseThrow().getAiFillStatus())
                .isEqualTo(AiFillStatus.STOPPED);
        assertThat(rows.findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING))
                .isEmpty();
    }

    private ImportPreview savedDraftWithOneRow() {
        ImportPreview preview = ImportPreview.jira(MANAGER, PROJECT, null, null, false, Instant.now());
        preview.saveAsDraft(Instant.now());
        previews.save(preview);
        rows.save(row(preview, 1));
        return preview;
    }

    @Test
    void ofTwoStartsAtTheSameTimeOnlyOneIsAccepted_AC_018_17() {
        ImportPreview first = savedDraftWithOneRow();
        ImportPreview second = savedDraftWithOneRow();
        List<CompletableFuture<ImportPreviewResponse>> later = new ArrayList<>();

        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            aiFills.start(MANAGER, first.getId());
            later.add(CompletableFuture.supplyAsync(() -> aiFills.start(MANAGER, second.getId())));
            // the first start is not committed yet, so the second one cannot decide
            assertThatThrownBy(() -> later.get(0).get(500, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
        });

        assertThatThrownBy(() -> later.get(0).get(10, TimeUnit.SECONDS))
                .cause()
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG_NEW_IMPORT_2"));
        assertThat(previews.findById(first.getId()).orElseThrow().isAiFillRunning())
                .isTrue();
        assertThat(previews.findById(second.getId()).orElseThrow().getAiFillStatus())
                .isNull();
    }

    private void assertRejected(ImportPreview next) {
        assertThatThrownBy(() -> aiFills.start(MANAGER, next.getId()))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG_NEW_IMPORT_2"));
    }

    private ImportPreview startedDraft() {
        ImportPreview preview = savedDraftWithOneRow();
        rows.save(row(preview, 2));
        aiFills.start(MANAGER, preview.getId());
        return previews.findById(preview.getId()).orElseThrow();
    }

    @Test
    void aStoppedRunCountsUntilItsJobHasEnded_AC_018_17() {
        ImportPreview stopped = startedDraft();
        ImportPreview next = savedDraftWithOneRow();

        job(() -> {
                    aiFills.stop(MANAGER, stopped.getId());
                    assertRejected(stopped);
                    assertRejected(next);
                })
                .execute(stopped.getAiFillRunId());

        assertThat(aiFills.start(MANAGER, next.getId()).aiFill())
                .isEqualTo(new AiFillState(AiFillStatus.RUNNING, 0, 1));
    }

    @Test
    void aRunWhosePreviewIsGoneCountsUntilItsJobHasEnded_AC_018_17() {
        ImportPreview gone = startedDraft();
        ImportPreview next = savedDraftWithOneRow();

        job(() -> {
                    previews.deleteById(gone.getId());
                    assertRejected(next);
                })
                .execute(gone.getAiFillRunId());

        assertThat(aiFills.start(MANAGER, next.getId()).aiFill())
                .isEqualTo(new AiFillState(AiFillStatus.RUNNING, 0, 1));
    }

    @Test
    void aStartEndsARunWithoutProgressForAnHourEvenIfNoJobPickedItUp_AC_018_18() {
        ImportPreview stalled = startedDraft();
        ImportPreview next = savedDraftWithOneRow();
        jdbc.update("update ai_fill_job set updated_at = updated_at - interval '59 minutes'");
        assertRejected(next);
        jdbc.update("update ai_fill_job set updated_at = updated_at - interval '2 minutes'");

        aiFills.start(MANAGER, next.getId());

        assertThat(previews.findById(stalled.getId()).orElseThrow().getAiFillStatus())
                .isEqualTo(AiFillStatus.STOPPED);
        assertThat(rows.findByIdPreviewIdAndAiFillStatus(stalled.getId(), AiFillRowStatus.DRAFTING))
                .isEmpty();
        ImportPreview started = previews.findById(next.getId()).orElseThrow();
        assertThat(started.isAiFillRunning()).isTrue();
        assertThat(jobs.findRunIds()).containsExactly(started.getAiFillRunId());
    }

    /** A started run over rows 1 to 3 of a Jira preview, as Start commits it. */
    private ImportPreview savedRun(UUID runId) {
        ImportPreview preview = ImportPreview.jira(MANAGER, PROJECT, null, null, false, Instant.now());
        preview.startAiFill(runId, 3);
        previews.save(preview);
        rows.saveAll(List.of(drafting(preview, 1), drafting(preview, 2), drafting(preview, 3)));
        return preview;
    }

    private static ImportPreviewRow drafting(ImportPreview preview, int rowNo) {
        ImportPreviewRow row = row(preview, rowNo);
        row.markDrafting();
        return row;
    }

    /** The job with an {@code ai} that drafts every row, running the action while it drafts the second one. */
    private AiFillJobHandler job(Runnable whileDraftingTheSecond) {
        SolutionAiService ai = mock(SolutionAiService.class);
        when(ai.draftBatch(anyList(), any())).thenAnswer(call -> {
            int total = call.<List<IssueContent>>getArgument(0).size();
            BatchProgress progress = call.getArgument(1);
            for (int i = 0; i < total; i++) {
                if (i == 1) {
                    whileDraftingTheSecond.run();
                }
                if (!progress.onIssueDone(i, i + 1, total, DRAFT)) {
                    break;
                }
            }
            return List.of();
        });
        return new AiFillJobHandler(previews, rows, jobs, ai, Clock.systemUTC(), transactions);
    }

    @Test
    void eachDraftIsVisibleWhileTheRunGoesOnAndTheRunEndsDone_AC_018_5_AC_018_10() {
        UUID run = UUID.randomUUID();
        ImportPreview preview = savedRun(run);
        List<ImportPreviewResponse> during = new ArrayList<>();

        job(() -> during.add(previewService.preview(MANAGER, preview.getId()))).execute(run);

        assertThat(during.get(0).aiFill()).isEqualTo(new AiFillState(AiFillStatus.RUNNING, 1, 3));
        assertThat(during.get(0).aiDraftedNotOpenedCount()).isEqualTo(1);
        assertThat(previewService.preview(MANAGER, preview.getId()).aiFill())
                .isEqualTo(new AiFillState(AiFillStatus.DONE, 3, 3));
        ImportPreviewRow third =
                rows.findById(new ImportPreviewRow.Id(preview.getId(), 3)).orElseThrow();
        assertThat(third.getStatus()).isEqualTo(PreviewRowStatus.VALID);
        assertThat(third.getAiFindings()).containsExactly(FINDING);
    }

    @Test
    void stopAndDeleteEndTheJobAtItsNextRow_AC_018_8_AC_018_9() {
        UUID stopped = UUID.randomUUID();
        ImportPreview preview = savedRun(stopped);
        job(() -> aiFills.stop(MANAGER, preview.getId())).execute(stopped);

        assertThat(previewService.preview(MANAGER, preview.getId()).aiFill())
                .isEqualTo(new AiFillState(AiFillStatus.STOPPED, 1, 3));
        assertThat(rows.findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING))
                .isEmpty();
        previews.deleteById(preview.getId());

        UUID deleted = UUID.randomUUID();
        ImportPreview gone = savedRun(deleted);
        job(() -> previews.deleteById(gone.getId())).execute(deleted);

        assertThat(previews.count()).isZero();
        assertThat(rows.count()).isZero();
    }

    @Test
    void onlyRunsWithoutProgressAreStuck_AC_018_10() {
        Instant now = Instant.now();
        UUID lost = UUID.randomUUID();
        UUID neverPickedUp = UUID.randomUUID();
        savedDraft(lost, now.minusSeconds(7200), null);
        savedDraft(neverPickedUp, null, null);
        savedDraft(UUID.randomUUID(), now.minusSeconds(60), null);
        savedDraft(UUID.randomUUID(), now.minusSeconds(7200), AiFillStatus.DONE);

        assertThat(previews.findStuckAiFillRuns(now.minusSeconds(3600))).containsExactlyInAnyOrder(lost, neverPickedUp);

        aiFills.stopStuckRuns();

        assertThat(previews.findStuckAiFillRuns(now.minusSeconds(3600))).isEmpty();
    }

    private void savedDraft(UUID runId, Instant progressAt, AiFillStatus ended) {
        ImportPreview preview = ImportPreview.jira(MANAGER, PROJECT, null, null, false, Instant.now());
        preview.saveAsDraft(Instant.now());
        preview.startAiFill(runId, 1);
        if (progressAt != null) {
            preview.aiFillPickedUp(progressAt);
        }
        if (ended != null) {
            preview.finishAiFill(ended);
        }
        previews.save(preview);
    }

    @Test
    void saveAsDraftDoesNotUndoAConcurrentAiFillStep_BUG_490() {
        ImportPreview saved = savedRun(UUID.randomUUID());
        TransactionTemplate outer = new TransactionTemplate(transactions);
        TransactionTemplate job = new TransactionTemplate(transactions);
        job.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        outer.executeWithoutResult(status -> {
            // Save as draft reads the preview without a lock, then the job ends the run, then Save as draft writes
            ImportPreview read = previews.findById(saved.getId()).orElseThrow();
            job.executeWithoutResult(
                    inner -> jdbc.update("update import_preview set ai_fill_status = 'DONE', ai_fill_done = 3"));
            read.saveAsDraft(Instant.now());
        });

        ImportPreview after = previews.findById(saved.getId()).orElseThrow();
        assertThat(after.isDraft()).isTrue();
        assertThat(after.getAiFillStatus()).isEqualTo(AiFillStatus.DONE);
        assertThat(after.getAiFillDone()).isEqualTo(3);
    }
}
