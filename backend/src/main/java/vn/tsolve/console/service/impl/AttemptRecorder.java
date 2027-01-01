package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.SignupAttempt;
import vn.tsolve.console.repository.ProvisioningAttemptRepository;
import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.service.ProvisioningProgress;

/**
 * Records creation attempts (AC-013.3). Each write is its own transaction and a failed one is only logged, so the
 * record never changes a creation (AC-013.4).
 */
@Service
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class AttemptRecorder {
    private static final Logger LOG = LoggerFactory.getLogger(AttemptRecorder.class);

    private final ProvisioningAttemptRepository attempts;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public AttemptRecorder(ProvisioningAttemptRepository attempts, ObjectProvider<Clock> clocks, BeanFactory beans) {
        this.attempts = attempts;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
        var manager = beans.getBean("registryTransactionManager", PlatformTransactionManager.class);
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    Attempt start(UUID signupId, String operator) {
        var attempt = new Attempt(UUID.randomUUID());
        save(attempt.id, () -> attempts.insert(attempt.id, signupId, operator, clock.instant()));
        return attempt;
    }

    /** For the Operator's read: a failure here is an error, not a missing record. */
    List<SignupAttempt> history(UUID signupId) {
        return attempts.history(signupId);
    }

    Optional<UUID> running(UUID signupId) {
        try {
            return attempts.running(signupId);
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Sign-up {} attempt was not read ({})",
                    signupId,
                    failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    void succeeded(UUID attemptId) {
        save(attemptId, () -> attempts.succeeded(attemptId, clock.instant()));
    }

    void failed(UUID attemptId, String reason) {
        save(attemptId, () -> attempts.failed(attemptId, reason, null, null, null, clock.instant()));
    }

    void refused(UUID attemptId, String field, String code, String rule) {
        save(
                attemptId,
                () -> attempts.failed(
                        attemptId, ProvisioningReason.REFUSED.name(), field, code, rule, clock.instant()));
    }

    private void save(UUID attemptId, Runnable write) {
        try {
            transactions.executeWithoutResult(tx -> write.run());
        } catch (RuntimeException failure) {
            // The class name only: a message can hold an email or a statement.
            LOG.warn(
                    "ref={} progress was not saved ({})",
                    attemptId,
                    failure.getClass().getSimpleName());
        }
    }

    /** The receiver of one creation; it also remembers what the answer needs, whether or not a write succeeded. */
    final class Attempt implements ProvisioningProgress {
        private final UUID id;
        private ProvisioningReason reason = ProvisioningReason.UNEXPECTED;
        private boolean cleanupNeeded;

        private Attempt(UUID id) {
            this.id = id;
        }

        UUID id() {
            return id;
        }

        /** The last reported reason, UNEXPECTED where the creation reported none. */
        ProvisioningReason reason() {
            return reason;
        }

        boolean cleanupNeeded() {
            return cleanupNeeded;
        }

        @Override
        public String reference() {
            return id.toString();
        }

        @Override
        public void started(ProvisioningStep step) {
            Instant at = clock.instant();
            save(id, () -> attempts.stepStarted(id, step.number(), at));
        }

        @Override
        public void done(ProvisioningStep step) {
            ended(step, "DONE");
        }

        @Override
        public void failed(ProvisioningStep step, ProvisioningReason reported) {
            reason = reported;
            ended(step, "FAILED");
        }

        @Override
        public void leftBehind() {
            cleanupNeeded = true;
            save(id, () -> attempts.leftBehind(id));
        }

        private void ended(ProvisioningStep step, String result) {
            Instant at = clock.instant();
            save(id, () -> attempts.stepEnded(id, step.number(), result, at));
        }
    }
}
