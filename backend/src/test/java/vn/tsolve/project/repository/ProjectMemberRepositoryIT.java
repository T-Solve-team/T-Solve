package vn.tsolve.project.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.project.dto.OwnProject;

class ProjectMemberRepositoryIT {
    private static final UUID USER = new UUID(24, 1);
    private static final UUID OTHER = new UUID(24, 2);
    private static final UUID ACTIVE = new UUID(24, 10);
    private static final UUID INACTIVE = new UUID(24, 11);
    private static final UUID NOT_MINE = new UUID(24, 12);

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final ProjectMemberRepository repository = new ProjectMemberRepository(new NamedParameterJdbcTemplate(db));

    @BeforeEach
    void seed() {
        cleanUp();
        for (UUID user : new UUID[] {USER, OTHER}) {
            db.update(
                    "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, 'My', 'ACTIVE', now())",
                    user,
                    user + "@my-tickets.test");
        }
        project(ACTIVE, "MTA", "ACTIVE", USER);
        project(INACTIVE, "MTB", "INACTIVE", USER);
        project(NOT_MINE, "MTC", "ACTIVE", OTHER);
    }

    @AfterEach
    void cleanUp() {
        db.update("DELETE FROM project_membership WHERE user_id IN (?, ?)", USER, OTHER);
        db.update("DELETE FROM project WHERE public_id IN (?, ?, ?)", ACTIVE, INACTIVE, NOT_MINE);
        db.update("DELETE FROM app_user WHERE id IN (?, ?)", USER, OTHER);
    }

    @Test
    void returnsOnlyTheActiveProjectsOfTheAccount_AC_024_1() {
        assertThat(repository.activeProjectsOf(USER)).containsExactly(new OwnProject(ACTIVE, "MTA"));
    }

    private void project(UUID id, String key, String status, UUID member) {
        db.update("INSERT INTO project(public_id, jira_project_key, status) VALUES (?, ?, ?)", id, key, status);
        db.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                member,
                id);
    }
}
