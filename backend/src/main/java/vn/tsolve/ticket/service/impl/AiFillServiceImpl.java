package vn.tsolve.ticket.service.impl;

import java.util.List;
import java.util.Map;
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
import vn.tsolve.ticket.entity.AiFillRowStatus;
import vn.tsolve.ticket.entity.AiFillStatus;
import vn.tsolve.ticket.entity.ImportPreview;
import vn.tsolve.ticket.entity.ImportPreviewRow;
import vn.tsolve.ticket.entity.ImportType;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.repository.ImportPreviewRowRepository;
import vn.tsolve.ticket.service.AiFillService;
import vn.tsolve.ticket.service.ImportPreviewService;
import vn.tsolve.ticket.service.ProjectAccess;

@Service
public class AiFillServiceImpl implements AiFillService {

    private static final Logger log = LoggerFactory.getLogger(AiFillServiceImpl.class);

    static final int MAX_ROWS = 100;

    /** A run was started; its job is queued only once the Drafting marks are committed. */
    record AiFillStarted(UUID runId) {}

    private final ImportPreviewRepository previews;
    private final ImportPreviewRowRepository previewRows;
    private final ImportPreviewService previewService;
    private final ProjectAccess projects;
    private final AiFillJobQueue queue;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate newTransaction;

    AiFillServiceImpl(
            ImportPreviewRepository previews,
            ImportPreviewRowRepository previewRows,
            ImportPreviewService previewService,
            ProjectAccess projects,
            AiFillJobQueue queue,
            ApplicationEventPublisher events,
            PlatformTransactionManager transactions) {
        this.previews = previews;
        this.previewRows = previewRows;
        this.previewService = previewService;
        this.projects = projects;
        this.queue = queue;
        this.events = events;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional
    public ImportPreviewResponse start(String user, long previewId) {
        ImportPreview preview = locked(user, previewId);
        if (preview.getImportType() != ImportType.WITHOUT_SOLUTION || preview.isAiFillRunning()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        List<ImportPreviewRow> rows = previewRows.findAiFillEligible(previewId, PageRequest.of(0, MAX_ROWS));
        if (rows.isEmpty()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        rows.forEach(ImportPreviewRow::markDrafting);
        UUID runId = UUID.randomUUID();
        preview.startAiFill(runId, rows.size());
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
        end(preview);
        return previewService.preview(user, previewId);
    }

    @TransactionalEventListener
    void queueJob(AiFillStarted started) {
        try {
            queue.enqueue(started.runId());
        } catch (RuntimeException failure) {
            // without a job the run would stay RUNNING until the Project Manager stops it
            newTransaction.executeWithoutResult(status -> previews.lockByAiFillRunId(started.runId())
                    .filter(ImportPreview::isAiFillRunning)
                    .ifPresent(preview -> {
                        end(preview);
                        log.warn(
                                "AI fill not queued for preview {}: {}",
                                preview.getId(),
                                failure.getClass().getSimpleName());
                    }));
        }
    }

    private void end(ImportPreview preview) {
        previewRows
                .findByIdPreviewIdAndAiFillStatus(preview.getId(), AiFillRowStatus.DRAFTING)
                .forEach(ImportPreviewRow::clearDrafting);
        preview.finishAiFill(AiFillStatus.STOPPED);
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
