package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import liquibase.Contexts;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.seed.AccountDemoSeed;
import vn.tsolve.platform.dto.SeedWorkspace;
import vn.tsolve.platform.service.DemoSeedContributor;
import vn.tsolve.project.seed.ProjectDemoSeed;
import vn.tsolve.workspace.seed.DepartmentDemoSeed;

/** The demo data of infra/seed on a migrated company database (platform AC-012.7, KAN-46). */
class DemoSeedContributorsIT {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final List<String> TABLES =
            List.of("department", "space", "app_user", "user_role", "space_manager", "project", "project_membership");

    private final ObjectMapper json = new ObjectMapper();
    private final Set<String> claimed = new HashSet<>();

    @ParameterizedTest
    @CsvSource({"0, demo_seed_first", "1, demo_seed_second"})
    void fillsAnEmptyWorkspaceOnceHoweverOftenItRuns_AC_012_7(int index, String database) throws Exception {
        JdbcClient db = JdbcClient.create(migrated(database));
        JsonNode workspace =
                json.readTree(new File("../infra/seed/demo-workspaces.json")).at("/workspaces/" + index);
        List<DemoSeedContributor> contributors = List.of(
                new DepartmentDemoSeed(db, json),
                new AccountDemoSeed(db, json, (id, email) -> claimed.add(id + email) || true),
                new ProjectDemoSeed(db, json));
        assertThat(contributors)
                .extracting(DemoSeedContributor::order)
                .isSorted()
                .doesNotHaveDuplicates();

        seed(contributors, workspace);
        List<Long> first = counts(db);
        seed(contributors, workspace);

        assertThat(counts(db)).isEqualTo(first);
        assertThat(count(db, "SELECT count(*) FROM space")).isEqualTo(count(db, "SELECT count(*) FROM department"));
        assertThat(db.sql("""
            SELECT count(p.project_id) FROM department d LEFT JOIN project p
                ON p.department_id = d.department_id AND p.status = 'ACTIVE' GROUP BY d.department_id
            """).query(Long.class).list())
                .hasSizeGreaterThanOrEqualTo(2)
                .allMatch(projects -> projects >= 2);
        // Every person and Project the file names is there; a wrong name in the file would add fewer rows.
        int people = workspace.at("/modules/identity/accounts").size();
        assertThat(count(db, "SELECT count(*) FROM app_user")).isEqualTo(people);
        assertThat(claimed).hasSize(people);
        int members = 0;
        for (JsonNode project : workspace.at("/modules/project/projects")) {
            members += 1 + project.get("resolvers").size();
        }
        assertThat(count(db, "SELECT count(*) FROM project_membership")).isEqualTo(members);
        assertThat(db.sql("SELECT DISTINCT role FROM user_role")
                        .query(String.class)
                        .list())
                .containsExactlyInAnyOrder("PROJECT_MANAGER", "TICKET_RESOLVER", "KNOWLEDGE_MANAGER");
        assertThat(count(db, "SELECT count(*) FROM space_manager")).isPositive();
        // GBR-20: a Project Manager belongs to the Department of the Project.
        assertThat(count(db, """
            SELECT count(*) FROM project p LEFT JOIN project_membership m
                ON m.project_id = p.public_id AND m.role_in_project = 'PROJECT_MANAGER'
            WHERE NOT EXISTS (SELECT 1 FROM user_department ud
                WHERE ud.user_id = m.user_id AND ud.department_id = p.department_id)
            """)).isZero();
        assertThat(count(db, """
            SELECT count(*) FROM (SELECT m.user_id FROM project_membership m
                JOIN project p ON p.public_id = m.project_id WHERE m.role_in_project = 'MEMBER'
                GROUP BY m.user_id HAVING count(DISTINCT p.department_id) > 1) AS several
            """)).isPositive();
        String domain = "%@" + workspace.get("googleDomain").asText();
        assertThat(db.sql("SELECT count(*) FROM app_user WHERE email NOT LIKE :domain")
                        .param("domain", domain)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @ParameterizedTest
    @CsvSource("0, demo_seed_refused")
    void stopsAtAnEmailOfAnotherWorkspaceWithoutNamingIt_AC_012_6(int index, String database) throws Exception {
        JdbcClient db = JdbcClient.create(migrated(database));
        JsonNode workspace =
                json.readTree(new File("../infra/seed/demo-workspaces.json")).at("/workspaces/" + index);
        var accounts = new AccountDemoSeed(db, json, (id, email) -> false);

        assertThatThrownBy(() -> seed(List.of(accounts), workspace))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("@");
        assertThat(count(db, "SELECT count(*) FROM app_user")).isZero();
    }

    private static void seed(List<DemoSeedContributor> contributors, JsonNode workspace) {
        for (DemoSeedContributor contributor : contributors) {
            String module = contributor.getClass().getPackageName().split("\\.")[2];
            contributor.seed(new SeedWorkspace(WORKSPACE, "demo", workspace.at("/modules/" + module)));
        }
    }

    private static List<Long> counts(JdbcClient db) {
        return TABLES.stream()
                .map(table -> count(db, "SELECT count(*) FROM " + table))
                .toList();
    }

    private static long count(JdbcClient db, String sql) {
        return db.sql(sql).query(Long.class).single();
    }

    private static DataSource migrated(String name) throws Exception {
        DataSource database = TwoTenantDatabases.emptyDatabase(name);
        try (var connection = database.getConnection();
                var liquibase = new Liquibase(
                        "db/changelog/db.changelog-master.xml",
                        new ClassLoaderResourceAccessor(),
                        new JdbcConnection(connection))) {
            liquibase.update(new Contexts());
        }
        return database;
    }
}
