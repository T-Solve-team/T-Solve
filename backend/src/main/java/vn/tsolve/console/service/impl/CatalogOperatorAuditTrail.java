package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.util.Optional;
import org.springframework.transaction.support.TransactionOperations;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.entity.OperatorAuditEntry;
import vn.tsolve.console.repository.OperatorAuditEntryRepository;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * platform's port for ops-script actions (AC-010.8 to AC-010.11): one entry in its own catalog transaction, the
 * actor, action and result exactly as given, and the Workspace id and company name when the catalog knows the site.
 */
public class CatalogOperatorAuditTrail implements OperatorAuditTrail {

    private final OperatorAuditEntryRepository repository;
    private final WorkspaceCatalog catalog;
    private final TransactionOperations newCatalogTransaction;
    private final Clock clock;

    /** @param newCatalogTransaction runs each call in a new transaction on the catalog transaction manager */
    public CatalogOperatorAuditTrail(
            OperatorAuditEntryRepository repository,
            WorkspaceCatalog catalog,
            TransactionOperations newCatalogTransaction,
            Clock clock) {
        this.repository = repository;
        this.catalog = catalog;
        this.newCatalogTransaction = newCatalogTransaction;
        this.clock = clock;
    }

    @Override
    public void record(String actor, String action, String siteName, String result) {
        requireText(actor, "actor");
        requireText(action, "action");
        requireText(siteName, "siteName");
        requireText(result, "result");
        Optional<WorkspaceSummary> workspace = catalog.findBySiteName(siteName);
        var entry = new OperatorAuditEntry(
                null,
                clock.instant(),
                actor,
                action,
                workspace.map(found -> AuditTargetType.WORKSPACE).orElse(null),
                workspace.map(WorkspaceSummary::id).orElse(null),
                workspace.map(WorkspaceSummary::companyName).orElse(null),
                workspace.map(WorkspaceSummary::siteName).orElse(siteName),
                null,
                null,
                null,
                null,
                result,
                null);
        newCatalogTransaction.executeWithoutResult(status -> repository.append(entry));
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("OperatorAuditTrail.record needs a non-blank " + name);
        }
    }
}
