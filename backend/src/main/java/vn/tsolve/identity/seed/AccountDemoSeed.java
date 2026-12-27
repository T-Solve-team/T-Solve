package vn.tsolve.identity.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.platform.dto.SeedWorkspace;
import vn.tsolve.platform.service.DemoSeedContributor;

/**
 * Demo Accounts with their Role and Department (platform AC-012.7, KAN-46). The Admin is not here: provisioning creates
 * it. A Knowledge Manager manages the Space of {@code managesSpaceOf}.
 */
@Component
@Profile("seed")
public class AccountDemoSeed implements DemoSeedContributor {
    private final JdbcClient jdbc;
    private final ObjectMapper json;
    private final WorkspaceEmailRegistry emails;

    public AccountDemoSeed(JdbcClient jdbc, ObjectMapper json, WorkspaceEmailRegistry emails) {
        this.jdbc = jdbc;
        this.json = json;
        this.emails = emails;
    }

    record Data(List<Person> accounts) {}

    record Person(String email, String fullName, Role role, String department, String managesSpaceOf) {}

    @Override
    public int order() {
        return 20;
    }

    @Override
    @Transactional
    public void seed(SeedWorkspace workspace) {
        for (Person person : json.convertValue(workspace.data(), Data.class).accounts()) {
            account(workspace.id(), person);
        }
    }

    // The messages name no person: SeedRunner's output carries no address (AC-012.1).
    private void account(UUID workspaceId, Person person) {
        String email = person.email().toLowerCase(Locale.ROOT);
        if (!emails.claim(workspaceId, email)) {
            throw new IllegalStateException("A demo email belongs to another Workspace");
        }
        int inserted = jdbc.sql("""
            INSERT INTO app_user (email, full_name, status, created_at)
            VALUES (:email, :name, 'ACTIVE', now())
            ON CONFLICT (email) DO NOTHING
            """)
                .param("email", email)
                .param("name", person.fullName())
                .update();
        if (inserted == 1 && person.department() != null) {
            jdbc.sql("""
                INSERT INTO user_department (user_id, department_id)
                SELECT u.id, d.department_id FROM app_user u JOIN department d ON d.name = :department
                WHERE u.email = :email
                """)
                    .param("department", person.department())
                    .param("email", email)
                    .update();
        }
        if (person.role() != Role.EMPLOYEE) {
            jdbc.sql("""
                INSERT INTO user_role (user_id, role, assigned_at)
                SELECT id, :role, now() FROM app_user WHERE email = :email
                ON CONFLICT (user_id, role) DO NOTHING
                """)
                    .param("role", person.role().name())
                    .param("email", email)
                    .update();
        }
        if (person.managesSpaceOf() != null) {
            jdbc.sql("""
                INSERT INTO space_manager (space_id, user_id, assigned_at)
                SELECT s.space_id, u.id, now()
                FROM space s JOIN department d ON d.department_id = s.department_id CROSS JOIN app_user u
                WHERE d.name = :department AND u.email = :email
                ON CONFLICT (space_id, user_id) DO NOTHING
                """)
                    .param("department", person.managesSpaceOf())
                    .param("email", email)
                    .update();
        }
    }
}
