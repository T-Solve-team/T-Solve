package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.InvitationResent;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.dto.WorkspaceActionRequest;
import vn.tsolve.console.dto.WorkspaceActionResult;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.exception.WorkspaceActionException;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.WorkspaceActionService;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.worker.service.EmailOutboxService;

@Service
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class WorkspaceActionServiceImpl implements WorkspaceActionService {
    private static final Logger log = LoggerFactory.getLogger(WorkspaceActionServiceImpl.class);

    private final WorkspaceActionRepository repository;
    private final WorkspaceProvisioning provisioning;
    private final OperatorAuditService audit;
    private final WorkspaceAccountReader accounts;
    private final ObjectProvider<EmailOutboxService> outboxes;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public WorkspaceActionServiceImpl(
            WorkspaceActionRepository repository,
            @Lazy WorkspaceProvisioning provisioning,
            OperatorAuditService audit,
            WorkspaceAccountReader accounts,
            ObjectProvider<EmailOutboxService> outboxes,
            ObjectProvider<Clock> clocks,
            BeanFactory beans) {
        this.repository = repository;
        this.provisioning = provisioning;
        this.audit = audit;
        this.accounts = accounts;
        this.outboxes = outboxes;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
        this.transactions =
                new TransactionTemplate(beans.getBean("registryTransactionManager", PlatformTransactionManager.class));
        // The response includes the outcome of queueing, so the action and audit must commit before the template
        // returns.
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public WorkspaceActionResult changeStatus(
            UUID id, WorkspaceStatus target, WorkspaceActionRequest request, String actor) {
        if ("OTHER".equals(request.reasonCode())
                && (request.note() == null || request.note().isBlank())) {
            throw new FieldMessageCodeException(HttpStatus.BAD_REQUEST, "MSG01", Map.of(), "note");
        }
        var action = transactions.execute(transaction -> {
            var workspace = repository.claim(id, request.version(), target).orElseThrow(() -> conflict(id));
            boolean suspend = target == WorkspaceStatus.SUSPENDED;
            try {
                if (suspend) {
                    provisioning.suspend(workspace.site());
                } else {
                    provisioning.reactivate(workspace.site());
                }
            } catch (RuntimeException failure) {
                throw new WorkspaceActionException(HttpStatus.BAD_GATEWAY, Map.of());
            }
            audit.record(new OperatorAuditRecord(
                    actor,
                    suspend ? "WORKSPACE_SUSPENDED" : "WORKSPACE_REACTIVATED",
                    AuditTargetType.WORKSPACE,
                    id,
                    workspace.company(),
                    workspace.site(),
                    null,
                    request.reasonCode(),
                    request.note(),
                    request.shareReason(),
                    "DONE",
                    null));
            return new CommittedAction(workspace.site(), workspace.version() + 1, clock.instant());
        });
        return new WorkspaceActionResult(target, action.version(), notifyAdmins(id, target, request, action));
    }

    @Override
    public InvitationResent resendFirstAdminInvitation(UUID id, String actor) {
        return transactions.execute(transaction -> {
            var workspace =
                    repository.find(id).orElseThrow(() -> new WorkspaceActionException(HttpStatus.NOT_FOUND, Map.of()));
            if (workspace.firstAdminAccountId() == null) {
                throw new WorkspaceActionException(HttpStatus.CONFLICT, Map.of());
            }
            String email;
            try {
                if (accounts.hasAdminSignedIn(id)) {
                    throw new BusinessRuleException("MSG140", Map.of());
                }
                email = accounts.accountEmail(id, workspace.firstAdminAccountId());
            } catch (BusinessRuleException refused) {
                throw refused;
            } catch (RuntimeException failure) {
                // Not logged: the message may carry the address.
                throw new WorkspaceActionException(HttpStatus.BAD_GATEWAY, Map.of());
            }
            // Audit first: if it fails nothing is sent; if the send fails the entry rolls back.
            audit.record(new OperatorAuditRecord(
                    actor,
                    "INVITATION_RESENT",
                    AuditTargetType.WORKSPACE,
                    id,
                    workspace.company(),
                    workspace.site(),
                    null,
                    null,
                    null,
                    false,
                    "DONE",
                    null));
            try {
                provisioning.resendFirstAdminInvitation(workspace.site());
            } catch (WorkspaceRuleException refused) {
                if ("MSG140".equals(refused.getCode())) {
                    throw refused;
                }
                throw new WorkspaceActionException(HttpStatus.BAD_GATEWAY, Map.of());
            } catch (RuntimeException failure) {
                // Not logged: the message may carry the address.
                throw new WorkspaceActionException(HttpStatus.BAD_GATEWAY, Map.of());
            }
            return new InvitationResent(email);
        });
    }

    private boolean notifyAdmins(
            UUID id, WorkspaceStatus target, WorkspaceActionRequest request, CommittedAction action) {
        List<String> recipients;
        WorkspaceActionEmail email;
        EmailOutboxService outbox;
        try {
            recipients = accounts.activeAdminEmails(id);
            if (recipients.isEmpty()) {
                return true;
            }
            email = WorkspaceActionEmail.compose(action.site(), target, action.at(), request);
            outbox = outboxes.getObject();
        } catch (RuntimeException ignored) {
            log.warn("Could not prepare workspace action email for workspace {}", id);
            return false;
        }

        boolean queued = true;
        for (String recipient : recipients) {
            try {
                outbox.queuePlatform(email.to(recipient));
            } catch (RuntimeException ignored) {
                queued = false;
            }
        }
        if (!queued) {
            log.warn("Could not queue all workspace action emails for workspace {}", id);
        }
        return queued;
    }

    private record CommittedAction(String site, int version, Instant at) {}

    private WorkspaceActionException conflict(UUID id) {
        var current =
                repository.conflict(id).orElseThrow(() -> new WorkspaceActionException(HttpStatus.NOT_FOUND, Map.of()));
        return new WorkspaceActionException(
                HttpStatus.CONFLICT,
                Map.of(
                        "status",
                        current.status(),
                        "operator",
                        current.actor(),
                        "at",
                        current.at().toString()));
    }
}
