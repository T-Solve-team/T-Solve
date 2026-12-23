package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.dto.ImportPreviewResponse;
import vn.tsolve.ticket.entity.AiFillJob;
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.repository.AiFillJobRepository;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.AiFillService;
import vn.tsolve.ticket.service.ImportPreviewService;
import vn.tsolve.ticket.service.ProjectAccess;

@Service
public class AiFillServiceImpl implements AiFillService {

    private static final Logger log = LoggerFactory.getLogger(AiFillServiceImpl.class);

    static final int MAX_ROWS = 100;
    static final Duration STUCK_AFTER = Duration.ofHours(1);

    /** A run was started; its job is queued only once the Drafting marks are committed. */
    record AiFillStarted(UUID runId) {}

    private final ImportPreviewRepository previews;
    private final ImportPreviewRowRepository previewRows;
    private final AiFillJobRepository jobs;
    private final ImportPreviewService previewService;
    private final ProjectAccess projects;
    private final AiFillJobQueue queue;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    AiFillServiceImpl(
            ImportPreviewRepository previews,
            ImportPreviewRowRepository previewRows,
            AiFillJobRepository jobs,
            ImportPreviewService previewService,
            ProjectAccess projects,
            AiFillJobQueue queue,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.previews = previews;
        this.previewRows = previewRows;
        this.jobs = jobs;
        this.previewService = previewService;
        this.projects = projects;
        this.queue = queue;
        this.events = events;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional
    public ImportPreviewResponse start(String user, long previewId) {
        previews.lockAiFillStart();
        ImportPreview preview = locked(user, previewId);
        if (preview.getImportType() != ImportType.WITHOUT_SOLUTION || preview.isAiFillRunning()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        List<ImportPreviewRow> rows = previewRows.findAiFillEligible(previewId, PageRequest.of(0, MAX_ROWS));
        if (rows.isEmpty()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        rejectUnlessEarlierJobsEnded();
        rows.forEach(ImportPreviewRow::markDrafting);
        UUID runId = UUID.randomUUID();
        preview.startAiFill(runId, rows.size());
        jobs.save(new AiFillJob(runId, Instant.now(clock)));
        events.publishEvent(new AiFillStarted(runId));
        return previewService.preview(user, previewId);
    }

    @Override
    @Transactional
    public ImportPreviewResponse stop(String user, long previewId) {
        ImportPreview preview = locked(user, previewId);
        if (!preview.isAiFillRunning()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // the job is not signalled: it sees the new status at its next row and answers stop to ai
        end(preview, previewRows, AiFillStatus.STOPPED);
        return previewService.preview(user, previewId);
    }

    @TransactionalEventListener
    void queueJob(AiFillStarted started) {
        try {
            queue.enqueue(started.runId());
        } catch (RuntimeException failure) {
            // without a job the run would stay RUNNING until the Project Manager stops it
            newTransaction.executeWithoutResult(status -> {
                previews.lockByAiFillRunId(started.runId())
                        .filter(ImportPreview::isAiFillRunning)
                        .ifPresent(preview -> {
                            end(preview, previewRows, AiFillStatus.STOPPED);
                            log.warn(
                                    "AI fill not queued for preview {}: {}",
                                    preview.getId(),
                                    failure.getClass().getSimpleName());
                        });
                jobs.deleteRun(started.runId());
            });
        }
    }

    // ponytail: a run still waiting in the queue when the daily cleanup runs is stopped too; keep a start time if
    // that ever happens in practice
    @Override
    public void stopStuckRuns() {
        Instant before = Instant.now(clock).minus(STUCK_AFTER);
        for (UUID runId : previews.findStuckAiFillRuns(before)) {
            try {
                newTransaction.executeWithoutResult(status -> previews.lockByAiFillRunId(runId)
                        .filter(ImportPreview::isAiFillRunning)
                        // the job may have gone on while this waited for the lock
                        .filter(p -> p.getAiFillUpdatedAt() == null
                                || p.getAiFillUpdatedAt().isBefore(before))
                        .ifPresent(preview -> {
                            end(preview, previewRows, AiFillStatus.STOPPED);
                            log.warn("AI fill ended early for preview {}: no progress", preview.getId());
                        }));
            } catch (RuntimeException failure) {
                log.warn(
                        "A stuck AI fill could not be stopped: {}",
                        failure.getClass().getSimpleName());
            }
        }
    }

    /**
     * One AI fill per Workspace, counted until its job has ended (AC-018.17); a job without progress must not keep the
     * others out (AC-018.18). The idle time is read under the preview lock, which the job holds when it stores a row.
     */
    private void rejectUnlessEarlierJobsEnded() {
        Instant before = Instant.now(clock).minus(STUCK_AFTER);
        for (UUID runId : jobs.findRunIds()) {
            Optional<ImportPreview> running = previews.lockByAiFillRunId(runId).filter(ImportPreview::isAiFillRunning);
            if (jobs.deleteIdleSince(runId, before) > 0) {
                running.ifPresent(preview -> {
                    end(preview, previewRows, AiFillStatus.STOPPED);
                    log.warn("AI fill ended early for preview {}: no progress", preview.getId());
                });
            } else if (jobs.existsByRunId(runId)) {
                throw new BusinessRuleException("MSG_NEW_IMPORT_2", Map.of());
            }
        }
    }

    /** Ends the run of a locked preview: no row keeps a Drafting mark. */
    static void end(ImportPreview preview, ImportPreviewRowRepository previewRows, AiFillStatus status) {
        previewRows
                .findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING)
                .forEach(ImportPreviewRow::clearDrafting);
        preview.finishAiFill(status);
    }

    /** The caller's own preview of a Project they still manage (AC-018.3), under the lock Confirm takes. */
    private ImportPreview locked(String user, long previewId) {
        ImportPreview preview = previews.lockByIdAndOwner(previewId, user)
                .orElseThrow(() -> new NotFoundException("Import preview " + previewId));
        if (!projects.managesActive(user, preview.getProjectId())) {
            throw new ProjectAccessDeniedException();
        }
        return preview;
    }
}
