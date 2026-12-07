package vn.tsolve.identity.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AccountHandoverRepository {
    private static final String OTHER_ACTIVE_MANAGER = """
            EXISTS (
                SELECT 1 FROM space_manager peer JOIN app_user u ON u.id = peer.user_id
                JOIN user_role r ON r.user_id = u.id AND r.role = 'KNOWLEDGE_MANAGER'
                WHERE peer.space_id = h.space_id AND peer.user_id <> h.user_id AND u.status = 'ACTIVE'
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public AccountHandoverRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UUID> pendingSpaceIds() {
        return jdbc.queryForList("""
                SELECT DISTINCT s.public_id FROM space s JOIN account_handover h ON h.space_id = s.space_id
                """, Map.of(), UUID.class);
    }

    public List<UUID> managedSpaceIds(Collection<UUID> userIds) {
        if (userIds.isEmpty()) return List.of();
        return jdbc.queryForList("""
                SELECT DISTINCT s.public_id FROM space s JOIN space_manager sm ON sm.space_id = s.space_id
                WHERE sm.user_id IN (:users)
                """, Map.of("users", userIds), UUID.class);
    }

    public void openForRemovedManagers(Collection<UUID> userIds, Collection<UUID> lockedSpaceIds) {
        if (userIds.isEmpty() || lockedSpaceIds.isEmpty()) return;
        jdbc.update(
                """
                INSERT INTO account_handover (user_id, space_id)
                SELECT h.user_id, h.space_id FROM space_manager h JOIN space s ON s.space_id = h.space_id
                WHERE h.user_id IN (:users) AND s.public_id IN (:spaces) AND NOT
                """ + OTHER_ACTIVE_MANAGER + "ON CONFLICT DO NOTHING",
                Map.of("users", userIds, "spaces", lockedSpaceIds));
    }

    public void closeForAccount(UUID userId) {
        jdbc.update("DELETE FROM account_handover WHERE user_id = :user", Map.of("user", userId));
    }

    public void closeCoveredSpaces(Collection<UUID> lockedSpaceIds) {
        if (lockedSpaceIds.isEmpty()) return;
        jdbc.update("""
                DELETE FROM account_handover h USING space s
                WHERE s.space_id = h.space_id AND s.public_id IN (:spaces) AND
                """ + OTHER_ACTIVE_MANAGER, Map.of("spaces", lockedSpaceIds));
    }
}
