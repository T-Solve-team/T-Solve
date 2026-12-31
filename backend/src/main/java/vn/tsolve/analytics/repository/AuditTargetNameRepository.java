package vn.tsolve.analytics.repository;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AuditTargetNameRepository {
    // Only these targets may expose a name, even when the audit entry contains details.
    private static final Map<String, String> QUERIES = Map.of(
            "TICKET", "select ticket_id, source_ticket_id from ticket where ticket_id in (:ids)",
            "USER", """
                    select id, case when full_name ~ '[^[:space:]]' then full_name else email end
                    from app_user where id in (:ids)
                    """,
            "PROJECT", "select public_id, jira_project_key from project where public_id in (:ids)",
            "DEPARTMENT", "select public_id, name from department where public_id in (:ids)",
            "WIKI_SPACE", "select public_id, name from space where public_id in (:ids)",
            "WIKI_FOLDER", "select folder_id, name from folder where folder_id in (:ids)",
            "WIKI_DOCUMENT", "select wiki_document_id, title from wiki_document where wiki_document_id in (:ids)",
            "WORKSPACE", "select workspace_id, company_name from workspace where workspace_id in (:ids)");

    private final NamedParameterJdbcTemplate jdbc;

    public AuditTargetNameRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static boolean supports(String type) {
        return QUERIES.containsKey(type);
    }

    public Map<UUID, String> findNames(String type, Set<UUID> ids) {
        String sql = QUERIES.get(type);
        if (sql == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new HashMap<>();
        jdbc.query(sql, Map.of("ids", ids), row -> {
            names.put(row.getObject(1, UUID.class), row.getString(2));
        });
        return names;
    }
}
