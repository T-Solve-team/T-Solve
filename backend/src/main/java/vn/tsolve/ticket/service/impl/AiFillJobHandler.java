package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.ai.dto.BatchDraft;
import vn.tsolve.ai.dto.IssueContent;
import vn.tsolve.ai.dto.SolutionSections;
import vn.tsolve.ai.service.SolutionAiService;
import vn.tsolve.ticket.dto.AiFinding;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.IssueComment;
import vn.tsolve.ticket.repository.AiFillJobRepository;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.worker.service.TenantJobHandler;

/**
 * Drafts the rows of one AI fill run (STORY-018); the record id is the run id. Each draft is stored in its own
 * transaction under the preview lock, and {@code ai} is never called inside one. No exception leaves the handler: a
 * failed insert can quote the row, and JobRunr would store and log it (AC-018.11).
 */
@Component
class AiFillJobHandler implements TenantJobHandler {

    private static final Logger log = LoggerFactory.getLogger(AiFillJobHandler.class);

    private record Run(List<Integer> rowNumbers, List<IssueContent> issues) {}

    /** Another delivery picked the run up: that one, or the idle rule (AC-018.18), removes the job (BUG-525). */
    private static final Run DELIVERED_AGAIN = new Run(List.of(), List.of());

    private final ImportPreviewRepository previews;
    private final ImportPreviewRowRepository previewRows;
    private final AiFillJobRepository jobs;
    private final SolutionAiService ai;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    AiFillJobHandler(
            ImportPreviewRepository previews,
            ImportPreviewRowRepository previewRows,
            AiFillJobRepository jobs,
            SolutionAiService ai,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.previews = previews;
        this.previewRows = previewRows;
        this.jobs = jobs;
        this.ai = ai;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public String handlerType() {
        return AiFillJobQueue.JOB_TYPE;
    }

    @Override
    public void execute(UUID runId) {
        boolean ownsJob = true;
        try {
            Run run = newTransaction.execute(status -> pickUp(runId));
            if (run == DELIVERED_AGAIN) {
                // the first delivery may still be drafting its current row (AC-018.17)
                ownsJob = false;
                return;
            }
            if (run == null) {
                return;
            }
            ai.draftBatch(
                    run.issues(),
                    (position, done, total, draft) -> Boolean.TRUE.equals(newTransaction.execute(
                            status -> store(runId, run.rowNumbers().get(position), draft))));
            newTransaction.executeWithoutResult(status -> finish(runId));
        } catch (RuntimeException failure) {
            endEarly(runId, failure);
        } finally {
            if (ownsJob) {
                jobEnded(runId);
            }
        }
    }

    /** Last, whatever happened to the run: only now is the worker thread free for the next AI fill (AC-018.17). */
    private void jobEnded(UUID runId) {
        try {
            newTransaction.executeWithoutResult(status -> jobs.deleteRun(runId));
        } catch (RuntimeException failure) {
            // the next start removes it once it is idle for an hour (AC-018.18)
            log.warn(
                    "An ended AI fill job could not be removed: {}",
                    failure.getClass().getSimpleName());
        }
    }

    /**
     * The rows to draft; null when the run ended before any delivery picked it up, or {@link #DELIVERED_AGAIN}.
     */
    private Run pickUp(UUID runId) {
        ImportPreview preview = previews.lockByAiFillRunId(runId).orElse(null);
        if (preview == null) {
            return null;
        }
        if (preview.getAiFillUpdatedAt() != null) {
            if (preview.isAiFillRunning()) {
                // the worker stopped in the middle of the run; it is not resumed, the Project Manager starts it again
                AiFillServiceImpl.end(preview, previewRows, AiFillStatus.STOPPED);
                log.warn("AI fill ended early for preview {}: delivered again", preview.getId());
            }
            return DELIVERED_AGAIN;
        }
        if (!preview.isAiFillRunning()) {
            return null;
        }
        preview.aiFillPickedUp(Instant.now(clock));
        List<ImportPreviewRow> rows =
                previewRows.findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING).stream()
                        .filter(ImportPreviewRow::isDrafting)
                        .sorted(Comparator.comparingInt(ImportPreviewRow::getRowNo))
                        .toList();
        return new Run(
                rows.stream().map(ImportPreviewRow::getRowNo).toList(),
                rows.stream().map(AiFillJobHandler::issue).toList());
    }

    private static IssueContent issue(ImportPreviewRow row) {
        return new IssueContent(
                row.getValues().title(),
                row.getValues().description(),
                row.getComments().stream()
                        // a suggestion nobody confirmed is not a solution (ai AC-004.6, BUG-676)
                        .filter(comment -> !comment.automatic())
                        .sorted(Comparator.comparing(
                                IssueComment::created, Comparator.nullsFirst(Comparator.naturalOrder())))
                        .map(IssueComment::body)
                        .toList());
    }

    /** False stops the batch: the run was stopped or replaced, or its preview is gone (AC-018.8, AC-018.9). */
    private boolean store(UUID runId, int rowNo, BatchDraft draft) {
        ImportPreview preview = running(runId).orElse(null);
        if (preview == null) {
            return false;
        }
        // a row the Project Manager filled, removed or published meanwhile keeps what it has (AC-018.7)
        previewRows
                .findById(new ImportPreviewRow.Id(preview.getId(), rowNo))
                .filter(ImportPreviewRow::isDrafting)
                .ifPresent(row -> {
                    if (draft.status() == BatchDraft.Status.DRAFTED) {
                        row.storeAiDraft(
                                sections(draft.sections()),
                                findings(draft),
                                draft.scan().aiChecked());
                    } else {
                        row.markAiFailed();
                    }
                });
        Instant now = Instant.now(clock);
        preview.aiFillRowDone(now);
        jobs.touch(runId, now);
        return true;
    }

    private static ImportPreviewRow.Sections sections(SolutionSections sections) {
        return new ImportPreviewRow.Sections(
                sections.symptoms(),
                sections.rootCause(),
                sections.resolutionSteps(),
                sections.workaround(),
                sections.scopeOfApplicability());
    }

    private static List<AiFinding> findings(BatchDraft draft) {
        return draft.scan().findings().stream()
                .map(f -> new AiFinding(f.kind().name(), f.section().name(), f.maskedExcerpt(), f.label()))
                .toList();
    }

    private void finish(UUID runId) {
        running(runId).ifPresent(preview -> {
            // a Removed row can still carry the mark; only a row still waiting for a draft makes the run incomplete
            boolean rowsLeft =
                    previewRows.findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING).stream()
                            .anyMatch(ImportPreviewRow::isDrafting);
            AiFillServiceImpl.end(preview, previewRows, rowsLeft ? AiFillStatus.STOPPED : AiFillStatus.DONE);
        });
    }

    private void endEarly(UUID runId, RuntimeException failure) {
        String cause = failure.getClass().getSimpleName();
        try {
            newTransaction.executeWithoutResult(status -> running(runId).ifPresent(preview -> {
                AiFillServiceImpl.end(preview, previewRows, AiFillStatus.STOPPED);
                log.warn("AI fill ended early for preview {}: {}", preview.getId(), cause);
            }));
        } catch (RuntimeException e) {
            // the daily cleanup ends the run
            log.warn(
                    "AI fill ended early ({}) and could not be stopped: {}",
                    cause,
                    e.getClass().getSimpleName());
        }
    }

    private Optional<ImportPreview> running(UUID runId) {
        return previews.lockByAiFillRunId(runId).filter(ImportPreview::isAiFillRunning);
    }
}
