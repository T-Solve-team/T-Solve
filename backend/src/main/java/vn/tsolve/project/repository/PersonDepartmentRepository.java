package vn.tsolve.project.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.project.dto.PersonDepartment;

/** Reads an account's full name and Active Department for project-integration state and Department decisions. */
@Repository
public class PersonDepartmentRepository {
    private static final String FIND_BY_ACCOUNT_ID = """
            SELECT u.id, u.full_name, d.public_id AS department_public_id, d.name AS department_name
            FROM app_user u
            LEFT JOIN department d ON d.department_id = u.department_id AND d.status = 'ACTIVE'
            WHERE u.id = :accountId
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public PersonDepartmentRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PersonDepartment> findByAccountId(UUID accountId) {
        if (accountId == null) {
            return Optional.empty();
        }
        List<PersonDepartment> rows =
                jdbc.query(FIND_BY_ACCOUNT_ID, Map.of("accountId", accountId), PersonDepartmentRepository::mapRow);
        return rows.stream().findFirst();
    }

    private static PersonDepartment mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new PersonDepartment(
                rs.getObject("id", UUID.class),
                rs.getString("full_name"),
                rs.getObject("department_public_id", UUID.class),
                rs.getString("department_name"));
    }
}
