package vn.tsolve.search.list.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import vn.tsolve.TSolveApplication;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.list.service.TicketListService;
import vn.tsolve.search.scope.dto.TicketDepartmentRef;
import vn.tsolve.search.scope.dto.TicketProjectRef;
import vn.tsolve.search.scope.service.VisibleScope;

@SpringBootTest(classes = {TSolveApplication.class, TicketListRepositoryIT.KnownWorkspaceConfig.class})
@AutoConfigureMockMvc
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused",
            "OLLAMA_BASE_URL=http://127.0.0.1:11434",
            "OLLAMA_CHAT_MODEL=test",
            "SEARCH_DEV_SCOPE="
        })
class TicketFilterOptionsIT {
    @ServiceConnection
    static final PostgreSQLContainer<?> DB = TicketListRepositoryIT.DB;

    private static final TSolveUser USER =
            new TSolveUser(UUID.randomUUID(), "resolver@example.test", "Resolver", Set.of(Role.TICKET_RESOLVER));

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TicketListService tickets;

    @MockBean
    private VisibleScope scope;

    @BeforeEach
    void clearTicketsAndCatalog() {
        jdbc.execute("TRUNCATE ticket_decision, ticket, project, department, app_user CASCADE");
    }

    @Test
    void returnsDistinctOptionsSortedByNameForVisibleSolutionScopes_AC_013_1() {
        TicketDepartmentRef engineering = department("Engineering", "ACTIVE");
        TicketDepartmentRef accounting = department("Accounting", "ACTIVE");
        TicketDepartmentRef sales = department("Sales", "ACTIVE");
        TicketProjectRef companyProject = project(engineering, "ALPHA");
        TicketProjectRef memberProject = project(engineering, "ZULU");
        TicketProjectRef ownDepartmentProject = project(accounting, "BETA");
        TicketProjectRef nonMemberProject = project(sales, "HIDDEN");
        TicketProjectRef deletedProject = project(department("Old", "DELETED"), "OLD");
        project(accounting, "UNUSED");
        when(scope.of(USER))
                .thenReturn(new VisibleScope.Scope(
                        Set.of(departmentId(accounting)),
                        Set.of(),
                        Set.of(projectId(memberProject)),
                        Optional.empty()));

        ticket(memberProject, "ZULU-1", "NEEDS_UPDATE", "PROJECT", 1, null);
        ticket(ownDepartmentProject, "BETA-1", "PUBLISHED", "DEPARTMENT", 1, null);
        ticket(companyProject, "ALPHA-1", "PUBLISHED", "COMPANY", 1, null);
        ticket(companyProject, "ALPHA-2", "PUBLISHED", "COMPANY", 1, null);
        ticket(nonMemberProject, "HIDDEN-1", "PUBLISHED", "PROJECT", 1, null);
        ticket(deletedProject, "OLD-1", "PUBLISHED", "COMPANY", 1, null);

        var options = tickets.filterOptions(USER);

        assertThat(options.projects()).containsExactly(companyProject, ownDepartmentProject, memberProject);
        assertThat(options.departments()).containsExactly(accounting, engineering);
    }

    @Test
    void takesOptionsOnlyFromTheHighestVisibleVersionOfEachChain_AC_013_1() {
        TicketDepartmentRef previousDepartment = department("Previous", "ACTIVE");
        TicketDepartmentRef currentDepartment = department("Current", "ACTIVE");
        TicketProjectRef previousProject = project(previousDepartment, "PREVIOUS");
        TicketProjectRef currentProject = project(currentDepartment, "CURRENT");
        when(scope.of(USER)).thenReturn(VisibleScope.Scope.empty());

        // Different Projects make it observable which version contributed the options.
        UUID first = ticket(previousProject, "CHAIN-1", "PUBLISHED", "COMPANY", 1, null);
        UUID second = ticket(currentProject, "CHAIN-1", "PUBLISHED", "COMPANY", 2, first);
        ticket(previousProject, "CHAIN-1", "DRAFT", "COMPANY", 3, second);

        var options = tickets.filterOptions(USER);

        assertThat(options.projects()).containsExactly(currentProject);
        assertThat(options.departments()).containsExactly(currentDepartment);
    }

    @Test
    void returnsTwoEmptyListsWhenAllTicketsAreOutsideScope_AC_013_3() {
        TicketProjectRef hiddenProject = project(department("Other", "ACTIVE"), "HIDDEN");
        ticket(hiddenProject, "HIDDEN-1", "PUBLISHED", "DEPARTMENT", 1, null);
        when(scope.of(USER)).thenReturn(VisibleScope.Scope.empty());

        var options = tickets.filterOptions(USER);

        assertThat(options.projects()).isEmpty();
        assertThat(options.departments()).isEmpty();
    }

    private TicketDepartmentRef department(String name, String status) {
        UUID publicId = UUID.randomUUID();
        jdbc.update("INSERT INTO department(name,status,public_id) VALUES (?,?,?)", name, status, publicId);
        return new TicketDepartmentRef(publicId, name);
    }

    private long departmentId(TicketDepartmentRef department) {
        return jdbc.queryForObject(
                "SELECT department_id FROM department WHERE public_id = ?", Long.class, department.departmentId());
    }

    private TicketProjectRef project(TicketDepartmentRef department, String key) {
        UUID publicId = jdbc.queryForObject(
                "INSERT INTO project(department_id,jira_project_key) VALUES (?,?) RETURNING public_id",
                UUID.class,
                departmentId(department),
                key);
        return new TicketProjectRef(publicId, key);
    }

    private long projectId(TicketProjectRef project) {
        return jdbc.queryForObject(
                "SELECT project_id FROM project WHERE public_id = ?", Long.class, project.projectId());
    }

    private UUID ticket(
            TicketProjectRef project, String key, String status, String solutionScope, int version, UUID replaces) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO ticket(ticket_id, source_ticket_id, project_id, source, status, title,
                    symptoms, root_cause, resolution_steps, scope, solution_scope, version, replaces_ticket_id)
                VALUES (?,?,?,?,?,?,'Symptoms','Root cause','Resolution','Scope',?,?,?)
                """,
                id,
                key,
                project.projectId(),
                version == 1 ? "CSV" : "UPDATE",
                status,
                key,
                solutionScope,
                version,
                replaces);
        return id;
    }
}
