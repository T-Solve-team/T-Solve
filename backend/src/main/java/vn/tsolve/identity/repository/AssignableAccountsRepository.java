package vn.tsolve.identity.repository;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.dto.DirectoryAccount;

@Repository
@Transactional(readOnly = true)
public class AssignableAccountsRepository {

    private static final String ELIGIBLE_PREDICATE = """
            u.status = 'ACTIVE'
            AND EXISTS (
                SELECT 1
                FROM user_role r
                WHERE r.user_id = u.id
                  AND r.role IN ('PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER')
            )
            """;

    private static final String SEARCH_SQL = """
            SELECT u.id, u.email, u.full_name
            FROM app_user u
            WHERE
            """ + ELIGIBLE_PREDICATE + """
            AND (
                lower(coalesce(u.full_name, '')) LIKE :pattern ESCAPE '\\'
                OR lower(u.email) LIKE :pattern ESCAPE '\\'
            )
            ORDER BY lower(nullif(btrim(u.full_name), '')) ASC NULLS LAST,
                     lower(u.email) ASC,
                     u.id ASC
            LIMIT :limit
            """;

    private static final String IS_ASSIGNABLE_SQL = """
            SELECT EXISTS (
                SELECT 1
                FROM app_user u
                WHERE u.id = :accountId
                  AND
            """ + ELIGIBLE_PREDICATE + """
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public AssignableAccountsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<DirectoryAccount> search(String query, int limit) {
        var parameters = new MapSqlParameterSource()
                .addValue("pattern", likePattern(query))
                .addValue("limit", limit);
        return List.copyOf(jdbc.query(
                SEARCH_SQL,
                parameters,
                (rs, rowNum) -> new DirectoryAccount(
                        rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("full_name"), true)));
    }

    public boolean isAssignable(UUID accountId) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject(IS_ASSIGNABLE_SQL, Map.of("accountId", accountId), Boolean.class));
    }

    private static String likePattern(String query) {
        if (query == null || query.isEmpty()) {
            return "%";
        }
        return "%"
                + query.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_")
                + "%";
    }
}
