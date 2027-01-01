package vn.tsolve.platform.service.impl;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.ProvisioningProgress;

/**
 * The current step of one creation: tells the receiver and writes the {@code ref=} log lines (AC-013.33, AC-013.36).
 * Only these lines carry {@code ref=}, and they never hold an exception message.
 */
class ProvisioningReporter {

    private static final Logger LOG = LoggerFactory.getLogger(ProvisioningReporter.class);

    private final ProvisioningProgress progress;
    private String reference;
    private ProvisioningStep step;
    private long startedAt;

    ProvisioningReporter(UUID workspaceId, ProvisioningProgress progress) {
        this.progress = progress;
        this.reference = workspaceId.toString();
        safely(() -> reference = progress.reference());
    }

    ProvisioningStep step() {
        return step;
    }

    void start(ProvisioningStep next) {
        step = next;
        startedAt = System.nanoTime();
        LOG.info("ref={} step=\"{}\" outcome=started", reference, step.label());
        safely(() -> progress.started(next));
    }

    void done() {
        LOG.info("ref={} step=\"{}\" outcome=done durationMs={}", reference, step.label(), elapsedMillis());
        safely(() -> progress.done(step));
    }

    void failed(RuntimeException failure, ProvisioningReason reason) {
        LOG.info(
                "ref={} step=\"{}\" outcome=failed durationMs={} error={}",
                reference,
                step.label(),
                elapsedMillis(),
                failure.getClass().getSimpleName());
        safely(() -> progress.failed(step, reason));
    }

    void leftBehind() {
        safely(progress::leftBehind);
    }

    /** Must see the failure before its message and cause are stripped. */
    ProvisioningReason reasonFor(RuntimeException failure) {
        if (failure instanceof WorkspaceRuleException) {
            return ProvisioningReason.REFUSED;
        }
        return switch (step) {
            case DATABASE, TABLES, WORKSPACE_IDENTITY -> ProvisioningReason.DATABASE_CREATE;
            case CATALOG_RECORD, SIGN_IN_SETUP, FIRST_ADMIN_ACCOUNT -> {
                // Our database first: a refused database connection also has an IOException as its cause.
                if (failure instanceof DataAccessException || failure instanceof TransactionException) {
                    yield ProvisioningReason.DATABASE_WRITE;
                }
                yield step == ProvisioningStep.SIGN_IN_SETUP && causedByIo(failure)
                        ? ProvisioningReason.KEYCLOAK_NO_ANSWER
                        : ProvisioningReason.UNEXPECTED;
            }
            case CHECKS, INVITATION_EMAIL -> ProvisioningReason.UNEXPECTED;
        };
    }

    private static boolean causedByIo(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private long elapsedMillis() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }

    private static void safely(Runnable report) {
        try {
            report.run();
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Provisioning progress report failed ({})",
                    failure.getClass().getSimpleName());
        }
    }
}
