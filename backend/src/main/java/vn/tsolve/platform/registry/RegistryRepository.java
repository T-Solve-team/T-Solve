package vn.tsolve.platform.registry;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;

/**
 * Reads the Registry tables, claims Workspace emails and records schema versions over {@code registryJdbcClient}.
 */
public class RegistryRepository {

    private static final String SUMMARY_COLUMNS =
            "workspace_id, site_name, company_name, status, google_domain, keycloak_organization_id, jira_site_url, jira_cloud_id, version, created_at";
    private static final int SIZE_TIMEOUT_SECONDS = 10;

    private final JdbcClient jdbc;

    public RegistryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<WorkspaceSummary> findById(UUID workspaceId) {
        if (workspaceId == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace WHERE workspace_id = ?")
                .param(workspaceId)
                .query(RegistryRepository::mapSummary)
                .optional();
    }

    public Optional<WorkspaceSummary> findBySiteName(String siteName) {
        if (siteName == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace WHERE site_name = lower(?)")
                .param(siteName)
                .query(RegistryRepository::mapSummary)
                .optional();
    }

    public Optional<WorkspaceSummary> findByGoogleDomain(String googleDomain) {
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace WHERE lower(google_domain) = lower(?)")
                .param(googleDomain)
                .query(RegistryRepository::mapSummary)
                .optional();
    }

    public Optional<WorkspaceSummary> findByCloudId(String cloudId) {
        if (cloudId == null) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace WHERE jira_cloud_id = ?")
                .param(cloudId)
                .query(RegistryRepository::mapSummary)
                .optional();
    }

    /** What the pool of a Workspace connects with; {@code dbPassword} is the encrypted value. Never logged. */
    record WorkspaceConnection(String dbName, String dbUser, String dbPassword, String siteName) {}

    /** For tenant routing only: connection data never leaves {@code platform} (AC-004.18). */
    Optional<WorkspaceConnection> findConnection(UUID workspaceId) {
        return jdbc.sql("SELECT db_name, db_user, db_password, site_name FROM tenant_workspace WHERE workspace_id = ?")
                .param(workspaceId)
                .query((rs, rowNum) -> new WorkspaceConnection(
                        rs.getString("db_name"),
                        rs.getString("db_user"),
                        rs.getString("db_password"),
                        rs.getString("site_name")))
                .optional();
    }

    /** One row's database, for the startup migrator; {@code dbPassword} is the encrypted value. Never logged. */
    public record WorkspaceDatabase(
            UUID workspaceId,
            String siteName,
            WorkspaceStatus status,
            String dbName,
            String dbUser,
            String dbPassword) {}

    /** Every row, whatever its status, ordered by {@code site_name}. Only for {@code platform} (AC-004.18). */
    public List<WorkspaceDatabase> findAllConnections() {
        return jdbc.sql("SELECT workspace_id, site_name, status, db_name, db_user, db_password FROM tenant_workspace "
                        + "ORDER BY site_name")
                .query((rs, rowNum) -> new WorkspaceDatabase(
                        rs.getObject("workspace_id", UUID.class),
                        rs.getString("site_name"),
                        WorkspaceStatus.valueOf(rs.getString("status")),
                        rs.getString("db_name"),
                        rs.getString("db_user"),
                        rs.getString("db_password")))
                .list();
    }

    /** Size in bytes of one Workspace database, read as the Registry user (needs {@code pg_read_all_stats}, D3). */
    public long databaseSize(String dbName) {
        // JdbcClient has no statement timeout: borrow its connection and set one on a statement of our own.
        return jdbc.sql("SELECT 1").query((ResultSetExtractor<Long>) borrowed -> {
            Connection connection = borrowed.getStatement().getConnection();
            try (PreparedStatement size = connection.prepareStatement("SELECT pg_database_size(?)")) {
                size.setQueryTimeout(SIZE_TIMEOUT_SECONDS);
                size.setString(1, dbName);
                try (ResultSet rows = size.executeQuery()) {
                    rows.next();
                    return rows.getLong(1);
                }
            }
        });
    }

    /** A new Workspace row to insert into {@code tenant_workspace} and {@code workspace_email}; password is encrypted. */
    public record NewWorkspace(
            UUID workspaceId,
            String siteName,
            String companyName,
            WorkspaceStatus status,
            String dbName,
            String dbUser,
            String dbPassword,
            String schemaVersion,
            String googleDomain,
            String adminEmail) {}

    /** Inserts the Workspace row and claims its first Admin's lower-case email in the current Registry transaction. */
    public void insert(NewWorkspace row) {
        jdbc.sql("INSERT INTO tenant_workspace (workspace_id, site_name, company_name, status, db_name, db_user, "
                        + "db_password, schema_version, google_domain, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now())")
                .param(row.workspaceId())
                .param(row.siteName())
                .param(row.companyName())
                .param(row.status().name())
                .param(row.dbName())
                .param(row.dbUser())
                .param(row.dbPassword())
                .param(row.schemaVersion())
                .param(row.googleDomain())
                .update();
        jdbc.sql("INSERT INTO workspace_email (email, workspace_id) VALUES (?, ?)")
                .param(row.adminEmail())
                .param(row.workspaceId())
                .update();
    }

    /** Records the Keycloak Organization id returned by sign-in provisioning (AC-001.34, AC-013.22). */
    public void updateKeycloakOrganizationId(UUID workspaceId, String keycloakOrganizationId) {
        jdbc.sql("UPDATE tenant_workspace SET keycloak_organization_id = ?, updated_at = now() WHERE workspace_id = ?")
                .param(keycloakOrganizationId)
                .param(workspaceId)
                .update();
    }

    /** Records the id of the first Admin Account returned by {@code FirstAdminCreator} (AC-001.35, AC-013.1). */
    public void updateFirstAdminAccountId(UUID workspaceId, UUID firstAdminAccountId) {
        jdbc.sql("UPDATE tenant_workspace SET first_admin_account_id = ?, updated_at = now() WHERE workspace_id = ?")
                .param(firstAdminAccountId)
                .param(workspaceId)
                .update();
    }

    /** Empty when the Workspace has no recorded first Admin (AC-013.28). */
    public Optional<UUID> findFirstAdminAccountId(UUID workspaceId) {
        return jdbc.sql("SELECT first_admin_account_id FROM tenant_workspace "
                        + "WHERE workspace_id = ? AND first_admin_account_id IS NOT NULL")
                .param(workspaceId)
                .query((rs, rowNum) -> rs.getObject("first_admin_account_id", UUID.class))
                .optional();
    }

    /**
     * Moves one Workspace from {@code from} to {@code to}; empty when no row matched (unknown site, or not in
     * {@code from}), so of two concurrent callers exactly one gets the id.
     */
    public Optional<UUID> updateStatus(String siteName, WorkspaceStatus from, WorkspaceStatus to) {
        return jdbc.sql("UPDATE tenant_workspace SET status = ?, updated_at = now() "
                        + "WHERE site_name = ? AND status = ? RETURNING workspace_id")
                .param(to.name())
                .param(siteName)
                .param(from.name())
                .query((rs, rowNum) -> rs.getObject("workspace_id", UUID.class))
                .optional();
    }

    /** Removes a partially provisioned Workspace's Registry rows during saga compensation (AC-013.6). */
    public void deleteWorkspace(UUID workspaceId) {
        jdbc.sql("DELETE FROM workspace_email WHERE workspace_id = ?")
                .param(workspaceId)
                .update();
        jdbc.sql("DELETE FROM tenant_workspace WHERE workspace_id = ?")
                .param(workspaceId)
                .update();
    }

    /** The tenant changelog version last applied to that Workspace's database (AC-001.15). */
    public void updateSchemaVersion(UUID workspaceId, String schemaVersion) {
        jdbc.sql("UPDATE tenant_workspace SET schema_version = ?, updated_at = now() WHERE workspace_id = ?")
                .param(schemaVersion)
                .param(workspaceId)
                .update();
    }

    public List<WorkspaceSummary> findByStatus(WorkspaceStatus status) {
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace WHERE status = ?")
                .param(status.name())
                .query(RegistryRepository::mapSummary)
                .list();
    }

    public List<WorkspaceSummary> findAll() {
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + " FROM tenant_workspace "
                        + "ORDER BY lower(company_name), site_name")
                .query(RegistryRepository::mapSummary)
                .list();
    }

    public List<UUID> findAllIdsOldestFirst() {
        return jdbc.sql("SELECT workspace_id FROM tenant_workspace ORDER BY created_at, workspace_id")
                .query((rs, rowNum) -> rs.getObject("workspace_id", UUID.class))
                .list();
    }

    public Map<WorkspaceStatus, Long> countByStatus() {
        Map<WorkspaceStatus, Long> counts = new EnumMap<>(WorkspaceStatus.class);
        for (WorkspaceStatus status : WorkspaceStatus.values()) {
            counts.put(status, 0L);
        }
        jdbc.sql("SELECT status, count(*) AS total FROM tenant_workspace GROUP BY status")
                .query((rs, rowNum) -> {
                    counts.put(WorkspaceStatus.valueOf(rs.getString("status")), rs.getLong("total"));
                    return null;
                })
                .list();
        return counts;
    }

    public Optional<WorkspaceSummary> linkJiraSite(UUID workspaceId, String siteUrl, String cloudId) {
        return jdbc.sql("UPDATE tenant_workspace SET jira_site_url = ?, jira_cloud_id = ?, updated_at = now() "
                        + "WHERE workspace_id = ? AND jira_cloud_id IS NULL RETURNING " + SUMMARY_COLUMNS)
                .param(siteUrl)
                .param(cloudId)
                .param(workspaceId)
                .query(RegistryRepository::mapSummary)
                .optional();
    }

    public void insertEmailIfAbsent(String normalizedEmail, UUID workspaceId) {
        jdbc.sql("INSERT INTO workspace_email (email, workspace_id) VALUES (?, ?) ON CONFLICT (email) DO NOTHING")
                .param(normalizedEmail)
                .param(workspaceId)
                .update();
    }

    public Optional<UUID> emailOwner(String normalizedEmail) {
        return jdbc.sql("SELECT workspace_id FROM workspace_email WHERE email = ?")
                .param(normalizedEmail)
                .query((rs, rowNum) -> rs.getObject("workspace_id", UUID.class))
                .optional();
    }

    private static WorkspaceSummary mapSummary(ResultSet rs, int rowNum) throws SQLException {
        return new WorkspaceSummary(
                rs.getObject("workspace_id", UUID.class),
                rs.getString("site_name"),
                rs.getString("company_name"),
                WorkspaceStatus.valueOf(rs.getString("status")),
                rs.getString("google_domain"),
                Optional.ofNullable(rs.getString("keycloak_organization_id")),
                Optional.ofNullable(rs.getString("jira_site_url")),
                Optional.ofNullable(rs.getString("jira_cloud_id")),
                rs.getInt("version"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
