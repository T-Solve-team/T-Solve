package vn.tsolve.project.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.project.dto.PersonDepartment;

class PersonDepartmentRepositoryIT {
    private static final UUID ACTIVE_DEPT = new UUID(543, 1);
    private static final UUID INACTIVE_DEPT = new UUID(543, 2);
    private static final UUID USER_ACTIVE_DEPT = new UUID(543, 10);
    private static final UUID USER_INACTIVE_DEPT = new UUID(543, 11);
    private static final UUID USER_NO_DEPT = new UUID(543, 12);

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final PersonDepartmentRepository repository =
            new PersonDepartmentRepository(new NamedParameterJdbcTemplate(db));

    @BeforeEach
    void seed() {
        cleanUp();
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, 'PDR Active', 'ACTIVE')", ACTIVE_DEPT);
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, 'PDR Inactive', 'DEACTIVATED')",
                INACTIVE_DEPT);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at, department_id)"
                        + " SELECT ?, 'active@pdr-fixture.test', 'Alice Active', 'ACTIVE', now(), department_id"
                        + " FROM department WHERE public_id = ?",
                USER_ACTIVE_DEPT,
                ACTIVE_DEPT);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at, department_id)"
                        + " SELECT ?, 'inactive@pdr-fixture.test', 'Bob Inactive', 'ACTIVE', now(), department_id"
                        + " FROM department WHERE public_id = ?",
                USER_INACTIVE_DEPT,
                INACTIVE_DEPT);
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at, department_id)"
                        + " VALUES (?, 'none@pdr-fixture.test', 'Carol None', 'ACTIVE', now(), NULL)",
                USER_NO_DEPT);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM app_user WHERE email LIKE '%@pdr-fixture.test'");
        db.update("DELETE FROM department WHERE public_id IN (?, ?)", ACTIVE_DEPT, INACTIVE_DEPT);
    }

    @Test
    void returnsActiveDepartmentForAccount_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_ACTIVE_DEPT))
                .contains(new PersonDepartment(USER_ACTIVE_DEPT, "Alice Active", ACTIVE_DEPT, "PDR Active"));
    }

    @Test
    void returnsNullDepartmentWhenAccountDepartmentIsInactive_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_INACTIVE_DEPT))
                .contains(new PersonDepartment(USER_INACTIVE_DEPT, "Bob Inactive", null, null));
    }

    @Test
    void returnsNullDepartmentWhenAccountHasNoDepartment_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_NO_DEPT))
                .contains(new PersonDepartment(USER_NO_DEPT, "Carol None", null, null));
    }

    @Test
    void returnsEmptyWhenAccountDoesNotExist_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(UUID.randomUUID())).isEmpty();
        assertThat(repository.findByAccountId(null)).isEmpty();
    }
}
