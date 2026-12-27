package vn.tsolve.worker.service.impl;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;
import vn.tsolve.worker.repository.EmailOutboxRepository;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.util.EmailAddressRules;

public class EmailOutboxServiceImpl implements EmailOutboxService {
    private final EmailOutboxRepository repository;
    private final Supplier<Optional<UUID>> currentWorkspace;
    private final Supplier<UUID> requiredWorkspace;
    private final Clock clock;

    public EmailOutboxServiceImpl(EmailOutboxRepository repository, WorkerTenantService tenants, Clock clock) {
        this.repository = repository;
        this.currentWorkspace = tenants::currentWorkspaceId;
        this.requiredWorkspace = () -> currentWorkspace.get().orElseThrow(InvalidOutboundEmailException::new);
        this.clock = clock;
    }

    /** Keep the web process's NoTenantException for ordinary mail. Only queuePlatform may run unbound. */
    public EmailOutboxServiceImpl(EmailOutboxRepository repository, TenantContext tenants, Clock clock) {
        this.repository = repository;
        this.currentWorkspace = tenants::currentWorkspaceId;
        this.requiredWorkspace = tenants::requireWorkspaceId;
        this.clock = clock;
    }

    @Override
    public UUID queue(OutboundEmail outbound) {
        OutboundEmail email = EmailAddressRules.validate(outbound);
        return insert(requiredWorkspace.get(), email);
    }

    @Override
    public void queueAll(List<OutboundEmail> emails) {
        if (emails.isEmpty()) {
            return;
        }
        var validated = emails.stream().map(EmailAddressRules::validate).toList();
        UUID workspace = requiredWorkspace.get();
        try {
            repository.insertAll(workspace, validated, clock.instant());
        } catch (DataAccessException | TransactionException ignored) {
            throw new EmailOutboxUnavailableException();
        }
    }

    @Override
    public UUID queuePlatform(OutboundEmail outbound) {
        if (currentWorkspace.get().isPresent()) {
            throw new InvalidOutboundEmailException();
        }
        return insert(null, EmailAddressRules.validate(outbound));
    }

    private UUID insert(UUID workspace, OutboundEmail email) {
        UUID id = UUID.randomUUID();
        try {
            repository.insert(id, workspace, email, clock.instant());
        } catch (DataAccessException | TransactionException ignored) {
            throw new EmailOutboxUnavailableException();
        }
        return id;
    }
}
