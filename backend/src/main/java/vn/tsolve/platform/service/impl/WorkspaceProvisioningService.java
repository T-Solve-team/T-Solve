package vn.tsolve.platform.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.dto.WorkspaceReactivated;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.dto.WorkspaceSuspended;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.NewWorkspace;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.ProvisioningProgress;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;

/**
 * All-or-nothing saga that creates a Workspace database, applies its changelog, records it in the Registry, sets up
 * Keycloak sign-in, creates its first Admin and queues the invitation after commit (STORY-013).
 */
public class WorkspaceProvisioningService implements WorkspaceProvisioning {

    private static final Logger LOG = LoggerFactory.getLogger(WorkspaceProvisioningService.class);

    private final TenantDatabaseProvisioner dbProvisioner;
    private final TenantMigrator migrator;
    private final RegistryRepository registry;
    private final PasswordCipher cipher;
    private final TenantPoolRegistry poolRegistry;
    private final WorkspaceSignInProvisioner signInProvisioner;
    private final FirstAdminCreator firstAdminCreator;
    private final InvitationJobQueue invitationJobQueue;
    private final TenantContext tenantContext;
    private final TransactionTemplate transactions;
    private final WorkspaceRules rules;
    private final ApplicationEventPublisher events;

    public WorkspaceProvisioningService(
            TenantDatabaseProvisioner dbProvisioner,
            TenantMigrator migrator,
            RegistryRepository registry,
            PasswordCipher cipher,
            TenantPoolRegistry poolRegistry,
            WorkspaceSignInProvisioner signInProvisioner,
            FirstAdminCreator firstAdminCreator,
            InvitationJobQueue invitationJobQueue,
            TenantContext tenantContext,
            PlatformTransactionManager transactionManager,
            ApplicationEventPublisher events) {
        this.dbProvisioner = dbProvisioner;
        this.migrator = migrator;
        this.registry = registry;
        this.cipher = cipher;
        this.poolRegistry = poolRegistry;
        this.signInProvisioner = signInProvisioner;
        this.firstAdminCreator = firstAdminCreator;
        this.invitationJobQueue = invitationJobQueue;
        this.tenantContext = tenantContext;
        this.transactions = new TransactionTemplate(transactionManager);
        this.rules = new WorkspaceRules(registry);
        this.events = events;
    }

    @Override
    public WorkspaceSummary create(String siteName, String adminEmail, String googleDomain, String companyName) {
        UUID workspaceId = UUID.randomUUID();
        return create(workspaceId, siteName, adminEmail, googleDomain, companyName, workspaceId::toString);
    }

    @Override
    public WorkspaceSummary create(
            String siteName,
            String adminEmail,
            String googleDomain,
            String companyName,
            ProvisioningProgress progress) {
        return create(UUID.randomUUID(), siteName, adminEmail, googleDomain, companyName, progress);
    }

    private WorkspaceSummary create(
            UUID workspaceId,
            String siteName,
            String adminEmail,
            String googleDomain,
            String companyName,
            ProvisioningProgress progress) {
        var report = new ProvisioningReporter(workspaceId, progress);
        UUID firstAdminAccountId;
        WorkspaceSummary summary;

        try {
            report.start(ProvisioningStep.CHECKS);
            rules.check(siteName, adminEmail, googleDomain, companyName);
            String normalizedSiteName = siteName.trim().toLowerCase(Locale.ROOT);
            String normalizedEmail = adminEmail.trim().toLowerCase(Locale.ROOT);
            String normalizedGoogleDomain = googleDomain.trim().toLowerCase(Locale.ROOT);
            String trimmedCompanyName = companyName.trim();
            String dbName = dbProvisioner.databaseName(workspaceId);

            report.done();

            report.start(ProvisioningStep.DATABASE);
            String rawPassword = dbProvisioner.createDatabase(workspaceId);
            report.done();

            report.start(ProvisioningStep.TABLES);
            String schemaVersion = migrator.apply(dbName);
            report.done();

            report.start(ProvisioningStep.WORKSPACE_IDENTITY);
            dbProvisioner.writeIdentity(workspaceId);
            report.done();

            report.start(ProvisioningStep.CATALOG_RECORD);
            String encryptedPassword = cipher.encrypt(workspaceId, rawPassword);
            var row = new NewWorkspace(
                    workspaceId,
                    normalizedSiteName,
                    trimmedCompanyName,
                    WorkspaceStatus.ACTIVE,
                    dbName,
                    dbName,
                    encryptedPassword,
                    schemaVersion,
                    normalizedGoogleDomain,
                    normalizedEmail);
            transactions.executeWithoutResult(status -> registry.insert(row));

            report.done();

            report.start(ProvisioningStep.SIGN_IN_SETUP);
            Optional<String> orgId =
                    signInProvisioner.provision(workspaceId, normalizedSiteName, normalizedGoogleDomain);
            if (orgId.isPresent()) {
                String id = orgId.get();
                transactions.executeWithoutResult(status -> registry.updateKeycloakOrganizationId(workspaceId, id));
            }

            report.done();

            report.start(ProvisioningStep.FIRST_ADMIN_ACCOUNT);
            firstAdminAccountId = tenantContext.runIn(
                    workspaceId, () -> firstAdminCreator.createFirstAdmin(workspaceId, normalizedEmail));
            transactions.executeWithoutResult(
                    status -> registry.updateFirstAdminAccountId(workspaceId, firstAdminAccountId));

            summary = registry.findById(workspaceId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Workspace row missing after creation for " + normalizedSiteName));
            report.done();
        } catch (RuntimeException failure) {
            int currentStep = report.step().number();
            if (currentStep == 0) {
                report.failed(failure, report.reasonFor(failure));
                if (failure instanceof WorkspaceRuleException refusal) {
                    throw refusal;
                }
                throw new WorkspaceCreationFailedException(0, withoutMessage(failure));
            }
            RuntimeException thrown = null;
            if (currentStep == 4 && failure instanceof DuplicateKeyException duplicate) {
                // Thrown with no cause: the duplicate key message names the value.
                thrown = WorkspaceRules.lostRace(duplicate).orElse(null);
            }
            report.failed(failure, report.reasonFor(thrown == null ? failure : thrown));
            LOG.error(
                    "Provisioning of Workspace {} failed at step {} ({}); undoing",
                    workspaceId,
                    currentStep,
                    failure.getClass().getSimpleName());
            List<RuntimeException> undoFailures = compensate(workspaceId, currentStep);
            if (!undoFailures.isEmpty()) {
                report.leftBehind();
            }
            if (thrown == null) {
                thrown = new WorkspaceCreationFailedException(
                        currentStep, currentStep < 4 && failure.getCause() == null ? failure : withoutMessage(failure));
            }
            undoFailures.forEach(thrown::addSuppressed);
            throw thrown;
        }

        report.start(ProvisioningStep.INVITATION_EMAIL);
        try {
            invitationJobQueue.queueFirstAdminInvitation(workspaceId, firstAdminAccountId);
            report.done();
        } catch (RuntimeException failure) {
            report.failed(failure, report.reasonFor(failure));
            logQueueFailure(summary.siteName(), workspaceId, failure);
        }

        return summary;
    }

    @Override
    public void suspend(String siteName) {
        changeStatus(siteName, WorkspaceStatus.ACTIVE, WorkspaceStatus.SUSPENDED, WorkspaceSuspended::new);
    }

    @Override
    public void reactivate(String siteName) {
        changeStatus(siteName, WorkspaceStatus.SUSPENDED, WorkspaceStatus.ACTIVE, WorkspaceReactivated::new);
    }

    /** One conditional UPDATE decides the winner of two concurrent callers; the event goes out after the commit. */
    private void changeStatus(
            String siteName, WorkspaceStatus from, WorkspaceStatus to, Function<UUID, Object> eventFor) {
        String normalized = siteName == null ? "" : siteName.trim().toLowerCase(Locale.ROOT);
        transactions.executeWithoutResult(status -> {
            UUID workspaceId = registry.updateStatus(normalized, from, to).orElseThrow(() -> refusal(normalized, to));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    events.publishEvent(eventFor.apply(workspaceId));
                }
            });
        });
    }

    @Override
    public void resendFirstAdminInvitation(String siteName) {
        String normalized = siteName == null ? "" : siteName.trim().toLowerCase(Locale.ROOT);
        UUID workspaceId = registry.findBySiteName(normalized)
                .orElseThrow(() ->
                        new WorkspaceRuleException(null, "siteName", "There is no Workspace with that site name."))
                .id();
        UUID accountId = registry.findFirstAdminAccountId(workspaceId)
                .orElseThrow(() ->
                        new WorkspaceRuleException(null, "siteName", "The Workspace has no first Admin recorded."));
        if (tenantContext.runIn(workspaceId, () -> firstAdminCreator.hasSignedIn(workspaceId, accountId))) {
            throw new WorkspaceRuleException("MSG140", "siteName", "The first Admin has already signed in.");
        }
        try {
            invitationJobQueue.queueFirstAdminInvitation(workspaceId, accountId);
        } catch (RuntimeException failure) {
            logQueueFailure(normalized, workspaceId, failure);
            throw failure;
        }
    }

    private static void logQueueFailure(String siteName, UUID workspaceId, RuntimeException failure) {
        LOG.error(
                "Failed to queue first-Admin invitation for Workspace {} ({}): {}",
                siteName,
                workspaceId,
                failure.getClass().getSimpleName());
    }

    /** The rule never holds the refused site name. */
    private WorkspaceRuleException refusal(String normalizedSiteName, WorkspaceStatus to) {
        String rule = registry.findBySiteName(normalizedSiteName).isEmpty()
                ? "There is no Workspace with that site name."
                : "The Workspace is already " + (to == WorkspaceStatus.SUSPENDED ? "Suspended." : "Active.");
        return new WorkspaceRuleException(null, "siteName", rule);
    }

    /** Registry rows first, so the Workspace is invisible at once; every step is tried (BUG-462). */
    private List<RuntimeException> compensate(UUID workspaceId, int failedStep) {
        var failures = new ArrayList<RuntimeException>();
        undo(failures, () -> transactions.executeWithoutResult(status -> registry.deleteWorkspace(workspaceId)));
        undo(failures, () -> poolRegistry.evict(workspaceId));
        if (failedStep >= 5) {
            undo(failures, () -> signInProvisioner.remove(workspaceId));
        }
        undo(failures, () -> dbProvisioner.drop(workspaceId));
        return failures;
    }

    private static void undo(List<RuntimeException> failures, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException failure) {
            failures.add(failure);
        }
    }

    /** Registry checks and writes can name the Admin's email, and nested driver errors can include connection details. */
    private static RuntimeException withoutMessage(RuntimeException failure) {
        var safe = new RuntimeException(failure.getClass().getName());
        safe.setStackTrace(failure.getStackTrace());
        return safe;
    }
}
