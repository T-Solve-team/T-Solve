package vn.tsolve.identity.jiralink;

import java.sql.Timestamp;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Writes {@code jira_account_links} in the company database bound to the current request (AC-001.79). The table has
 * no Workspace column: the database is the Workspace.
 */
@Repository
public class JiraAccountLinkRepository {

    private final JdbcTemplate jdbc;

    public JiraAccountLinkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Links the tracker account to the Account: the Account's link to another tracker account goes (AC-001.79), and an
     * earlier link of the same tracker account is replaced (AC-001.79). Run it in a transaction so a failed insert
     * keeps the Account's earlier link.
     */
    public void upsert(JiraAccountLink link) {
        deleteOtherLink(link);
        jdbc.update(
                "INSERT INTO jira_account_links (tracker_account_id, account_id, linked_at) VALUES (?, ?, ?) "
                        + "ON CONFLICT (tracker_account_id) DO UPDATE "
                        + "SET account_id = EXCLUDED.account_id, linked_at = EXCLUDED.linked_at",
                link.trackerAccountId(),
                link.accountId(),
                Timestamp.from(link.linkedAt()));
    }

    /** Replaces a link in the sync transaction without taking a tracker account linked by a competing writer. */
    public boolean replaceForSync(JiraAccountLink link) {
        return Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> {
            var savepoint = connection.setSavepoint();
            boolean recorded;
            try {
                deleteOtherLink(link);
                recorded = jdbc.update("""
                        INSERT INTO jira_account_links (tracker_account_id, account_id, linked_at) VALUES (?, ?, ?)
                        ON CONFLICT (tracker_account_id) DO NOTHING
                        """, link.trackerAccountId(), link.accountId(), Timestamp.from(link.linkedAt()))
                        == 1;
            } catch (DataAccessException failure) {
                recorded = false;
            }
            if (!recorded) {
                // Keep the earlier link and report IDENTITY_CONFLICT if replacement fails (AC-001.79, AC-013.25).
                connection.rollback(savepoint);
            }
            connection.releaseSavepoint(savepoint);
            return recorded;
        }));
    }

    private void deleteOtherLink(JiraAccountLink link) {
        jdbc.update(
                "DELETE FROM jira_account_links WHERE account_id = ? AND tracker_account_id <> ?",
                link.accountId(),
                link.trackerAccountId());
    }

    /** The account each of these tracker accounts is linked to, whatever its status; unlinked ones are absent. */
    public Map<String, UUID> accountIds(Collection<String> trackerAccountIds) {
        Map<String, UUID> linked = new HashMap<>();
        if (trackerAccountIds.isEmpty()) {
            return linked;
        }
        new NamedParameterJdbcTemplate(jdbc)
                .query(
                        "SELECT tracker_account_id, account_id FROM jira_account_links "
                                + "WHERE tracker_account_id IN (:ids)",
                        Map.of("ids", trackerAccountIds),
                        row -> {
                            linked.put(row.getString("tracker_account_id"), row.getObject("account_id", UUID.class));
                        });
        return linked;
    }

    /** The tracker account the Account is linked to; an Account has at most one link (AC-001.79, AC-001.83). */
    public Optional<String> trackerAccountId(UUID accountId) {
        return jdbc
                .queryForList(
                        "SELECT tracker_account_id FROM jira_account_links WHERE account_id = ?",
                        String.class,
                        accountId)
                .stream()
                .findFirst();
    }

    /** The link of the tracker account, whatever the status of its Account (AC-001.77). */
    public Optional<JiraAccountLink> find(String trackerAccountId) {
        return jdbc
                .query(
                        "SELECT tracker_account_id, account_id, linked_at FROM jira_account_links "
                                + "WHERE tracker_account_id = ?",
                        (row, index) -> new JiraAccountLink(
                                row.getString("tracker_account_id"),
                                row.getObject("account_id", UUID.class),
                                row.getTimestamp("linked_at").toInstant()),
                        trackerAccountId)
                .stream()
                .findFirst();
    }
}
