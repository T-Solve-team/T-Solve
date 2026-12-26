package vn.tsolve.identity.service.impl;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.repository.JiraUserSyncRepository.AccountState;
import vn.tsolve.identity.repository.ProjectHandoverRepository;
import vn.tsolve.identity.service.ProjectHandoverService;
import vn.tsolve.identity.signin.IdentityClock;

@Service
public class ProjectHandoverServiceImpl implements ProjectHandoverService {
    private static final Logger log = LoggerFactory.getLogger(ProjectHandoverServiceImpl.class);
    private static final String MANAGER = "PROJECT_MANAGER";

    private final ProjectHandoverRepository repository;
    private final ApplicationEventPublisher events;
    private final IdentityClock clock;
    private final TransactionTemplate delivery;
    private final TransactionTemplate outsideTransaction;

    public ProjectHandoverServiceImpl(
            ProjectHandoverRepository repository,
            ApplicationEventPublisher events,
            IdentityClock clock,
            PlatformTransactionManager transactions) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
        this.delivery = new TransactionTemplate(transactions);
        this.delivery.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.outsideTransaction = new TransactionTemplate(transactions);
        this.outsideTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
    }

    @Override
    public void stage(UUID runId, List<AccountState> before, List<AccountState> after) {
        var previous = activeManagers(before);
        var current = activeManagers(after);
        var accounts = after.stream().collect(Collectors.toMap(AccountState::id, Function.identity()));
        for (AccountState account : before) {
            AccountState updated = accounts.get(account.id());
            boolean deactivated =
                    account.status() == AccountStatus.ACTIVE && updated.status() == AccountStatus.DEACTIVATED;
            account.memberships().forEach((project, role) -> {
                if (MANAGER.equals(role)
                        && (deactivated || !MANAGER.equals(updated.memberships().get(project)))) {
                    repository.add(project, account.id(), runId);
                }
            });
        }

        var now = clock.now();
        for (var waiting : repository.findWaiting()) {
            Set<UUID> managers = current.getOrDefault(waiting.projectId(), Set.of());
            if (managers.isEmpty()) {
                continue;
            }
            if (managers.contains(waiting.previousAccountId())) {
                repository.remove(waiting.id());
                continue;
            }
            Set<UUID> added = new HashSet<>(managers);
            added.removeAll(previous.getOrDefault(waiting.projectId(), Set.of()));
            Set<UUID> recipients = added.isEmpty() ? managers : added;
            String names = recipients.stream()
                    .map(accounts::get)
                    .map(ProjectHandoverServiceImpl::displayName)
                    .sorted()
                    .collect(Collectors.joining(", "));
            String text = "Handed over from " + displayName(accounts.get(waiting.previousAccountId())) + " to " + names;
            repository.markReady(waiting, recipients, text, now);
        }

        List<UUID> ready = repository.readyIds();
        if (!ready.isEmpty()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    ready.forEach(ProjectHandoverServiceImpl.this::deliver);
                }
            });
        }
    }

    private void deliver(UUID id) {
        try {
            // The reconciler's transaction has committed. A new transaction locks and acknowledges the
            // entry so overlapping dispatches cannot both deliver a successfully acknowledged event.
            delivery.executeWithoutResult(status -> repository.lockReady(id).ifPresent(event -> {
                // Notification writes must finish here so failures can propagate before acknowledgement.
                outsideTransaction.executeWithoutResult(ignored -> events.publishEvent(event));
                repository.remove(id);
            }));
        } catch (RuntimeException failure) {
            log.warn(
                    "Project hand-over delivery failed and remains pending ({})",
                    failure.getClass().getSimpleName());
        }
    }

    private static Map<UUID, Set<UUID>> activeManagers(List<AccountState> accounts) {
        Map<UUID, Set<UUID>> byProject = new HashMap<>();
        for (AccountState account : accounts) {
            if (account.status() == AccountStatus.ACTIVE) {
                account.memberships().forEach((project, role) -> {
                    if (MANAGER.equals(role)) {
                        byProject
                                .computeIfAbsent(project, ignored -> new HashSet<>())
                                .add(account.id());
                    }
                });
            }
        }
        return byProject;
    }

    private static String displayName(AccountState account) {
        return account.fullName() == null || account.fullName().isBlank() ? account.email() : account.fullName();
    }
}
