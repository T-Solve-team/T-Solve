package vn.tsolve.workspace.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * The Workspace the current work runs for: a worker job's (WorkerTenantService, present with the worker config), else
 * the web request's (TenantScope) — D28. WH7: none bound is a binding bug, never a default (AC-018.3).
 */
@Component
public class BoundWorkspace {

    private final TenantScope scope;
    private final ObjectProvider<WorkerTenantService> workers;

    public BoundWorkspace(TenantScope scope, ObjectProvider<WorkerTenantService> workers) {
        this.scope = scope;
        this.workers = workers;
    }

    public UUID id() {
        Optional<UUID> worker =
                Optional.ofNullable(workers.getIfAvailable()).flatMap(WorkerTenantService::currentWorkspaceId);
        if (worker.isPresent()) {
            return worker.get();
        }
        UUID requested;
        try {
            requested = scope.currentWorkspaceId();
        } catch (RuntimeException unbound) {
            throw new IllegalStateException("No Workspace is bound", unbound);
        }
        if (requested == null) {
            throw new IllegalStateException("No Workspace is bound");
        }
        return requested;
    }
}
