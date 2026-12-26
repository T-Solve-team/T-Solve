package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.service.GapSignalService;

@Service
public class GapSignalServiceImpl implements GapSignalService {

    private static final Logger log = LoggerFactory.getLogger(GapSignalServiceImpl.class);

    private final KnowledgeGapSignalRepository signals;
    private final GapJobQueue jobQueue;
    private final TransactionTemplate newTransaction;
    private final ObjectProvider<TenantContext> tenantContext;
    private final Clock clock;

    public GapSignalServiceImpl(
            KnowledgeGapSignalRepository signals,
            GapJobQueue jobQueue,
            PlatformTransactionManager transactionManager,
            ObjectProvider<TenantContext> tenantContext,
            ObjectProvider<Clock> clock) {
        this.signals = signals;
        this.jobQueue = jobQueue;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tenantContext = tenantContext;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    public Optional<UUID> record(GapSignalInput input) {
        if (!validate(input)) {
            return Optional.empty();
        }

        Optional<UUID> storedId = Optional.empty();
        try {
            storedId = Optional.ofNullable(
                    newTransaction.execute(status -> insert(input).orElse(null)));
            storedId.ifPresent(jobQueue::enqueueGrouping);
        } catch (RuntimeException failure) {
            logFailure(input.kind());
        }
        return storedId;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInCurrentTransaction(GapSignalInput input) {
        if (!validate(input)) {
            return;
        }

        try {
            insert(input).ifPresent(id -> enqueueAfterCommit(input.kind(), id));
        } catch (RuntimeException failure) {
            logFailure(input.kind());
            throw failure;
        }
    }

    private void enqueueAfterCommit(GapSignalKind kind, UUID signalId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    jobQueue.enqueueGrouping(signalId);
                } catch (RuntimeException failure) {
                    logFailure(kind);
                }
            }
        });
    }

    private void logFailure(GapSignalKind kind) {
        // Never pass the exception object to SLF4J: its message may quote text or SQL parameters.
        log.error("Knowledge gap signal not recorded: {} workspace={}", kind, workspaceIdForLog());
    }

    private boolean validate(GapSignalInput input) {
        if (input == null || !isValid(input)) {
            log.warn(
                    "Knowledge gap signal ignored: {} workspace={}",
                    kindForLog(input == null ? null : input.kind()),
                    workspaceIdForLog());
            return false;
        }
        return true;
    }

    private Optional<UUID> insert(GapSignalInput input) {
        String vectorLiteral = GapVectors.literal(input.vector());
        Instant receivedAt = Instant.now(clock);
        Instant occurredAt = input.occurredAt() != null ? input.occurredAt() : receivedAt;
        return signals.insertIfAbsent(
                input.kind().name(),
                input.sourceRef(),
                input.firstDepartmentId(),
                input.projectId(),
                input.text(),
                vectorLiteral,
                occurredAt,
                receivedAt);
    }

    private static boolean isValid(GapSignalInput input) {
        return input.kind() != null
                && input.sourceRef() != null
                && !input.sourceRef().isBlank()
                && input.text() != null
                && !input.text().isBlank()
                && GapVectors.isValid(input.vector());
    }

    private static String kindForLog(GapSignalKind kind) {
        return kind == null ? "UNKNOWN" : kind.name();
    }

    private String workspaceIdForLog() {
        TenantContext context = tenantContext.getIfAvailable();
        if (context == null) {
            return "unbound";
        }
        return context.currentWorkspaceId().map(UUID::toString).orElse("unbound");
    }
}
