package vn.tsolve.project.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.project.dto.PersonDepartments;

/** Reads an account's full name and Active Departments for project-integration state and Department decisions. */
@Repository
public class PersonDepartmentsRepository {
    private static final String DEPARTMENTS = """
            SELECT d.public_id, d.name
            FROM user_department ud JOIN department d ON d.department_id = ud.department_id AND d.status = 'ACTIVE'
            WHERE ud.user_id = :accountId
            ORDER BY lower(d.name), d.department_id
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PersonDepartmentsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PersonDepartments> findByAccountId(UUID accountId) {
        if (accountId == null) {
            return Optional.empty();
        }
        Map<String, UUID> account = Map.of("accountId", accountId);
        // One element for an account without a name: a null row value cannot be the first of a stream.
        List<Optional<String>> names = jdbc.query(
                "SELECT full_name FROM app_user WHERE id = :accountId",
                account,
                (row, index) -> Optional.ofNullable(row.getString("full_name")));
        return names.stream()
                .findFirst()
                .map(name -> new PersonDepartments(accountId, name.orElse(null), departments(account)));
    }

    private List<DepartmentRef> departments(Map<String, UUID> account) {
        return jdbc.query(
                DEPARTMENTS,
                account,
                (row, index) -> new DepartmentRef(row.getObject("public_id", UUID.class), row.getString("name")));
    }
}
