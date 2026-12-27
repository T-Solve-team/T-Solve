package vn.tsolve.project.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.UserDepartmentFixtures;
import vn.tsolve.project.dto.PersonDepartments;

class PersonDepartmentsRepositoryIT {
    private static final UUID ACTIVE_DEPT = new UUID(543, 1);
    private static final UUID INACTIVE_DEPT = new UUID(543, 2);
    private static final UUID SECOND_DEPT = new UUID(543, 3);
    private static final UUID USER_ACTIVE_DEPT = new UUID(543, 10);
    private static final UUID USER_INACTIVE_DEPT = new UUID(543, 11);
    private static final UUID USER_NO_DEPT = new UUID(543, 12);

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final PersonDepartmentsRepository repository =
            new PersonDepartmentsRepository(new NamedParameterJdbcTemplate(db));

    @BeforeEach
    void seed() {
        cleanUp();
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, 'PDR Active', 'ACTIVE')", ACTIVE_DEPT);
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, 'PDR Another', 'ACTIVE')", SECOND_DEPT);
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, 'PDR Inactive', 'DEACTIVATED')",
                INACTIVE_DEPT);
        user(USER_ACTIVE_DEPT, "active", "Alice Active", ACTIVE_DEPT, INACTIVE_DEPT, SECOND_DEPT);
        user(USER_INACTIVE_DEPT, "inactive", "Bob Inactive", INACTIVE_DEPT);
        user(USER_NO_DEPT, "none", "Carol None");
    }

    private void user(UUID id, String email, String name, UUID... departments) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                id,
                email + "@pdr-fixture.test",
                name);
        UserDepartmentFixtures.set(db, id, departments);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM app_user WHERE email LIKE '%@pdr-fixture.test'");
        db.update("DELETE FROM department WHERE public_id IN (?, ?, ?)", ACTIVE_DEPT, SECOND_DEPT, INACTIVE_DEPT);
    }

    @Test
    void returnsEveryActiveDepartmentByName_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_ACTIVE_DEPT))
                .contains(new PersonDepartments(
                        USER_ACTIVE_DEPT,
                        "Alice Active",
                        List.of(
                                new DepartmentRef(ACTIVE_DEPT, "PDR Active"),
                                new DepartmentRef(SECOND_DEPT, "PDR Another"))));
    }

    @Test
    void returnsNoDepartmentWhenAccountDepartmentIsInactive_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_INACTIVE_DEPT))
                .contains(new PersonDepartments(USER_INACTIVE_DEPT, "Bob Inactive", List.of()));
    }

    @Test
    void returnsNoDepartmentWhenAccountHasNoDepartment_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(USER_NO_DEPT))
                .contains(new PersonDepartments(USER_NO_DEPT, "Carol None", List.of()));
    }

    @Test
    void returnsEmptyWhenAccountDoesNotExist_AC_015_2_AC_015_6() {
        assertThat(repository.findByAccountId(UUID.randomUUID())).isEmpty();
        assertThat(repository.findByAccountId(null)).isEmpty();
    }
}
