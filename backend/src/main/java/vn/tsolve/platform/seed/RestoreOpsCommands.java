package vn.tsolve.platform.seed;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.platform.tenantdb.TenantMigrator;

/**
 * The two backend parts of {@code infra/ops/restore-workspace.sh} (STORY-017): the check before the restore and the
 * migration, identity check and Audit Log entry after it. Neither changes the Registry row or the status.
 */
@Component
@Profile("ops")
public class RestoreOpsCommands {

    private final RegistryRepository registry;
    private final TenantMigrator migrator;
    private final TenantContext tenant;
    private final JdbcTemplate jdbc;
    private final TenantAuditLog auditLog;

    public RestoreOpsCommands(
            RegistryRepository registry,
            TenantMigrator migrator,
            TenantContext tenant,
            JdbcTemplate jdbc,
            TenantAuditLog auditLog) {
        this.registry = registry;
        this.migrator = migrator;
        this.tenant = tenant;
        this.jdbc = jdbc;
        this.auditLog = auditLog;
    }

    /** What the script restores into. The password stays in the Registry. */
    record Target(UUID workspaceId, String dbName, String dbUser) {}

    /** The restore stopped at a named step. The message is fixed text: a cause can name a connection. */
    static final class RestoreFailedException extends RuntimeException {
        RestoreFailedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Refuses an unknown or Active Workspace (AC-017.3). */
    Target preflight(String siteName) {
        String site = siteName.trim().toLowerCase(Locale.ROOT);
        WorkspaceDatabase row = registry.findAllConnections().stream()
                .filter(workspace -> workspace.siteName().equals(site))
                .findFirst()
                .orElseThrow(() -> refusal("siteName", "There is no Workspace with that site name."));
        if (row.status() != WorkspaceStatus.SUSPENDED) {
            throw refusal("siteName", "The Workspace is Active: suspend it first.");
        }
        return new Target(row.workspaceId(), row.dbName(), row.dbUser());
    }

    /** Runs after the database and the files are back (AC-017.1, AC-017.4, AC-017.5). */
    void finish(String siteName, String snapshotTime, String consentRef, String actor) {
        if (consentRef == null || consentRef.isBlank()) {
            throw refusal("consentRef", "The consent reference is required.");
        }
        String time;
        try {
            time = OffsetDateTime.parse(String.valueOf(snapshotTime))
                    .toInstant()
                    .toString();
        } catch (DateTimeException invalid) {
            throw refusal("snapshotTime", "The snapshot time is not a date and time with an offset.");
        }
        Target target = preflight(siteName); // again: it can have been reactivated during the restore (edge 115)

        step("tenant changelog", () -> migrator.apply(target.dbName()));
        step(
                "tenant_identity check",
                () -> tenant.runIn(target.workspaceId(), () -> {
                    UUID owner = jdbc.queryForObject("SELECT tenant_id FROM tenant_identity", UUID.class);
                    if (!target.workspaceId().equals(owner)) {
                        throw new IllegalStateException("tenant_identity names another Workspace");
                    }
                }));
        try {
            tenant.runIn(
                    target.workspaceId(),
                    () -> auditLog.record(
                            "WORKSPACE_RESTORED",
                            actor,
                            Map.of("snapshotTime", time, "consentRef", consentRef.trim())));
        } catch (RuntimeException failure) {
            throw new RestoreFailedException(
                    "The restore is done but not recorded in the Workspace's Audit Log. Do not reactivate the "
                            + "Workspace: go back first, as the runbook says, then run the restore again.",
                    failure);
        }
    }

    private static void step(String name, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            throw new RestoreFailedException("The restore failed at step: " + name + ".", failure);
        }
    }

    private static WorkspaceRuleException refusal(String field, String rule) {
        return new WorkspaceRuleException(null, field, rule);
    }
}
