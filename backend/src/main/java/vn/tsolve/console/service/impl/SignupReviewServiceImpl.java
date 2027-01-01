package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.dto.SignupApproved;
import vn.tsolve.console.dto.SignupAttempt;
import vn.tsolve.console.dto.SignupProgress;
import vn.tsolve.console.dto.SignupRejected;
import vn.tsolve.console.dto.SignupReview;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository.Decision;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.SignupReviewService;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.SiteNameRule;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.worker.service.EmailOutboxService;

@Service
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class SignupReviewServiceImpl implements SignupReviewService {
    private static final Logger LOG = LoggerFactory.getLogger(SignupReviewServiceImpl.class);

    private final WorkspaceSignupRepository signups;
    private final WorkspaceCatalog catalog;
    private final WorkspaceActionRepository workspaces;
    private final WorkspaceProvisioning provisioning;
    private final OperatorAuditService audit;
    private final SignupEmails emails;
    private final Clock clock;
    private final TransactionTemplate transactions;
    private final ConsoleProperties settings;
    private final AttemptRecorder attempts;
    private final String origin;

    public SignupReviewServiceImpl(
            WorkspaceSignupRepository signups,
            WorkspaceCatalog catalog,
            WorkspaceActionRepository workspaces,
            @Lazy WorkspaceProvisioning provisioning,
            OperatorAuditService audit,
            @Lazy EmailOutboxService outbox,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String origin,
            ObjectProvider<Clock> clocks,
            BeanFactory beans,
            ConsoleProperties settings,
            AttemptRecorder attempts) {
        this.attempts = attempts;
        this.settings = settings;
        this.signups = signups;
        this.catalog = catalog;
        this.workspaces = workspaces;
        this.provisioning = provisioning;
        this.audit = audit;
        this.emails = new SignupEmails(outbox, origin);
        this.origin = origin;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
        var manager = beans.getBean("registryTransactionManager", PlatformTransactionManager.class);
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Page<SignupReview> list(String view, int page, int size) {
        if (!"OPEN".equals(view) && !"HISTORY".equals(view)) throw badField("view");
        if (page < 0) throw badField("page");
        if (size < 1 || size > 50) throw badField("size");
        return signups.list("HISTORY".equals(view), settings.stuckBefore(clock.instant()), PageRequest.of(page, size));
    }

    @Override
    public SignupProgress progress(UUID id) {
        var signup = signups.find(id).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        String siteUrl = "APPROVED".equals(signup.status()) ? origin.replace("{slug}", signup.siteName()) : null;
        Instant oldest = clock.instant().minus(Duration.ofDays(settings.logRetentionDays()));
        var history = attempts.history(id).stream()
                .map(attempt -> withLogs(attempt, attempt.startedAt().isBefore(oldest)))
                .toList();
        return new SignupProgress(history, siteUrl, settings.logRetentionDays());
    }

    /** The Grafana links of an attempt and its steps (AC-013.11); none once its lines are gone (AC-013.12). */
    private SignupAttempt withLogs(SignupAttempt attempt, boolean expired) {
        var page = expired
                ? Optional.<String>empty()
                : settings.grafanaPage("/d/tsolve-provisioning-log?var-ref=" + attempt.referenceId());
        var steps = attempt.steps().stream()
                .map(step -> step.withLogUrl(page.map(url -> logRange(url, step.startedAt(), step.endedAt()))
                        .orElse(null)))
                .toList();
        return attempt.withLogs(
                page.map(url -> logRange(url, attempt.startedAt(), null)).orElse(null), expired, steps);
    }

    /** 5 s on each side: a step's first line is written before its start is recorded. No end means "now". */
    private static String logRange(String url, Instant from, Instant to) {
        return url + "&from=" + from.minusSeconds(5).toEpochMilli() + "&to="
                + (to == null ? "now" : to.plusSeconds(5).toEpochMilli());
    }

    private static FieldMessageCodeException badField(String field) {
        return new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG06", Map.of(), field);
    }

    @Override
    public SignupApproved approve(UUID id, int version, String actor) {
        var claim = transactions.execute(
                tx -> signups.claim(id, version, actor, clock.instant()).orElseThrow(() -> conflict(current(id))));
        // Outside the claim's transaction: a failed insert must not roll back the claim (AC-013.4).
        var attempt = attempts.start(id, actor);
        WorkspaceSummary workspace;
        try {
            workspace = provisioning.create(
                    claim.siteName(), claim.email(), claim.googleDomain(), claim.companyName(), attempt);
        } catch (RuntimeException failure) {
            String step =
                    switch (failure) {
                        case WorkspaceCreationFailedException failed -> Integer.toString(failed.step());
                        case WorkspaceRuleException rule -> "0";
                        default -> "unknown";
                    };
            LOG.warn(
                    "Sign-up {} creation failed at step {} ({})",
                    id,
                    step,
                    failure.getClass().getSimpleName());
            if (failure.getSuppressed().length > 0) {
                // Class names only: a message can hold an email or connection details.
                LOG.error(
                        "Sign-up {} creation failed at step {} and its undo also failed ({})",
                        id,
                        step,
                        Arrays.stream(failure.getSuppressed())
                                .map(undo -> undo.getClass().getSimpleName())
                                .toList());
            }
            restore(claim, step);
            if (failure instanceof WorkspaceRuleException rule) throw refused(claim, step, rule, attempt);
            attempts.failed(attempt.id(), attempt.reason().name());
            throw SignupProblem.creationFailed(step, attempt.cleanupNeeded());
        }

        // A failed audit here must leave the committed claim, and its running attempt, for the timeout job.
        approveClaim(claim, workspace.id(), true);
        attempts.succeeded(attempt.id());
        return new SignupApproved(workspace.siteName());
    }

    private SignupProblem refused(
            SignupReview claim, String step, WorkspaceRuleException rule, AttemptRecorder.Attempt attempt) {
        String taken = taken(claim, rule);
        String code = rule.getCode();
        // platform gives a site name refusal no code (AC-004.6).
        if (code == null && "siteName".equals(rule.getField())) {
            if (taken != null) code = "MSG125";
            else if (!SiteNameRule.isValid(claim.siteName())) code = "MSG126";
            else if (SiteNameRule.isReserved(claim.siteName())) code = "MSG139";
        }
        attempts.refused(attempt.id(), rule.getField(), code, code == null ? rule.getRule() : null);
        return SignupProblem.fieldRefused(step, taken, rule.getField(), code, rule.getRule(), attempt.cleanupNeeded());
    }

    private String taken(SignupReview claim, WorkspaceRuleException rule) {
        if ("siteName".equals(rule.getField())
                && catalog.findBySiteName(claim.siteName()).isPresent()) {
            return "SITE_NAME";
        }
        if ("googleDomain".equals(rule.getField())
                && catalog.findAll().stream().anyMatch(w -> claim.googleDomain().equalsIgnoreCase(w.googleDomain()))) {
            return "GOOGLE_DOMAIN";
        }
        return null;
    }

    @Override
    public void reconcile(SignupReview claim) {
        // Read before the Sign-up moves: once restored, a new approval can add an attempt of its own.
        var running = attempts.running(claim.signupId());
        catalog.findBySiteName(claim.siteName())
                .filter(w -> claim.googleDomain().equalsIgnoreCase(w.googleDomain()))
                .ifPresentOrElse(
                        w -> {
                            if (approveFinished(claim, w.id())) running.ifPresent(attempts::succeeded);
                        },
                        () -> {
                            if (restore(claim, "timeout")) running.ifPresent(a -> attempts.failed(a, "TIMEOUT"));
                        });
    }

    /** A Workspace without its first Admin is unfinished: operations clean it up (AC-004.7). */
    private boolean approveFinished(SignupReview claim, UUID workspaceId) {
        if (workspaces
                .find(workspaceId)
                .map(WorkspaceActionRepository.Found::firstAdminAccountId)
                .isPresent()) {
            return approveClaim(claim, workspaceId, false);
        }
        LOG.error(
                "Sign-up {} stays PROVISIONING: Workspace {} has no first Admin recorded",
                claim.signupId(),
                workspaceId);
        return false;
    }

    /** True where this call approved the Sign-up. */
    private boolean approveClaim(SignupReview claim, UUID workspaceId, boolean fromCreate) {
        return transactions.execute(tx -> {
            if (signups.approve(claim.signupId(), claim.version(), workspaceId, fromCreate)) {
                record(claim, "SIGNUP_APPROVED", null, "DONE");
                return true;
            }
            if (fromCreate) {
                var current = current(claim.signupId());
                if (!"APPROVED".equals(current.status()) || !workspaceId.equals(current.workspaceId())) {
                    LOG.error(
                            "Sign-up {} was decided again, but Workspace {} was created for it",
                            claim.signupId(),
                            workspaceId);
                    throw conflict(current);
                }
            }
            return false;
        });
    }

    /** True where this call moved the Sign-up back. */
    private boolean restore(SignupReview claim, String step) {
        return transactions.execute(tx -> {
            if (!signups.restore(claim.signupId(), claim.version(), step)) return false;
            record(claim, "SIGNUP_APPROVE_FAILED", null, "FAILED: " + step);
            return true;
        });
    }

    @Override
    public SignupRejected reject(UUID id, int version, String reason, String actor) {
        String trimmed = reason == null ? "" : reason.strip();
        if (trimmed.isEmpty()) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG01", Map.of("field_name", "Reason"), "reason");
        }
        if (trimmed.codePointCount(0, trimmed.length()) > 500) {
            throw new FieldMessageCodeException(
                    HttpStatus.BAD_REQUEST, "MSG06", Map.of("reason", "REASON_TOO_LONG"), "reason");
        }
        var rejected = transactions.execute(tx -> {
            var row = signups.reject(id, version, trimmed, actor, clock.instant())
                    .orElseThrow(() -> conflict(current(id)));
            record(row, "SIGNUP_REJECTED", trimmed, "DONE");
            return row;
        });
        return new SignupRejected(emails.queueRejected(rejected.email(), rejected.companyName(), trimmed));
    }

    private void record(SignupReview row, String action, String note, String result) {
        audit.record(new OperatorAuditRecord(
                row.actedBy(),
                action,
                AuditTargetType.SIGNUP,
                row.signupId(),
                row.companyName(),
                row.siteName(),
                SignupCodeServiceImpl.mask(row.email()),
                null,
                note,
                null,
                result,
                null));
    }

    private Decision current(UUID id) {
        return signups.decision(id).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
    }

    private static SignupProblem conflict(Decision decision) {
        return SignupProblem.conflict(
                decision.status(), decision.actor(), decision.at().toString());
    }
}
