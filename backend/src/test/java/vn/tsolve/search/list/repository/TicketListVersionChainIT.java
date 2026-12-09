package vn.tsolve.search.list.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.List;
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
import vn.tsolve.search.list.dto.TicketListQuery;
import vn.tsolve.search.list.dto.TicketSummaryResponse;
import vn.tsolve.search.list.service.TicketListService;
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
class TicketListVersionChainIT {
    @ServiceConnection
    static final PostgreSQLContainer<?> DB = TicketListRepositoryIT.DB;

    private static final TSolveUser USER =
            new TSolveUser(UUID.randomUUID(), "writer@example.test", "Writer", Set.of(Role.TICKET_RESOLVER));

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TicketListService tickets;

    @MockBean
    private VisibleScope scope;

    private long ticketSequence;
    private UUID otherWriter;
    private UUID itProject;

    @BeforeEach
    void seed() {
        ticketSequence = 0;
        jdbc.execute("TRUNCATE ticket_decision, ticket, project, department, app_user CASCADE");
        account(USER.id(), "writer@example.test");
        otherWriter = UUID.randomUUID();
        account(otherWriter, "other@example.test");
        long department = jdbc.queryForObject(
                "INSERT INTO department(name,status,public_id) VALUES ('IT','ACTIVE',?) RETURNING department_id",
                Long.class,
                UUID.randomUUID());
        itProject = jdbc.queryForObject(
                "INSERT INTO project(department_id,jira_project_key) VALUES (?,'ITSUP') RETURNING public_id",
                UUID.class,
                department);
        when(scope.of(any()))
                .thenReturn(new VisibleScope.Scope(Set.of(department), Set.of(), Set.of(), Optional.of(USER.id())));
    }

    @Test
    void keepsHighestVisibleVersionBeforeFilteringAndCounting_AC_006_13() {
        ticket(itProject, "CHAIN-1", "PUBLISHED", null, "First version");
        nextVersion("CHAIN-1", 2, "DRAFT", otherWriter);
        assertThat(list("CHAIN-1", null))
                .extracting(TicketSummaryResponse::title)
                .containsExactly("First version");

        nextVersion("CHAIN-1", 3, "DRAFT", USER.id());
        var page = tickets.list(USER, listQuery("CHAIN-1", null, 0, 1));
        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).extracting(TicketSummaryResponse::title).containsExactly("Version 3");
        assertThat(list("CHAIN-1", "PUBLISHED")).isEmpty();
        assertThat(list("First version", null)).isEmpty();
    }

    @Test
    void excludesChainWithNoVisibleVersions_AC_006_14() {
        ticket(itProject, "IT-3", "UNPUBLISHED", otherWriter, "Other writer");
        nextVersion("IT-3", 2, "DRAFT", otherWriter);

        assertThat(list("IT-3", null)).isEmpty();
    }

    private List<TicketSummaryResponse> list(String keyword, String status) {
        return tickets.list(USER, listQuery(keyword, status, null, null)).getContent();
    }

    private static TicketListQuery listQuery(String keyword, String status, Integer page, Integer size) {
        return new TicketListQuery(keyword, null, null, null, status, null, null, page, size, null);
    }

    private void account(UUID id, String email) {
        jdbc.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at) VALUES (?,?,'Writer','ACTIVE',now())",
                id,
                email);
    }

    private void ticket(UUID projectId, String key, String status, UUID writerId, String title) {
        jdbc.update("""
                INSERT INTO ticket(ticket_id, source_ticket_id, project_id, source, status, title, writer, writer_id,
                    symptoms, root_cause, resolution_steps, scope, updated_at)
                VALUES (?,?,?,'CSV',?,?,'Writer',?,'Symptoms','Root cause','Resolution','Scope',
                    '2026-11-01T00:00:00Z')
                """, new UUID(0, ++ticketSequence), key, projectId, status, title, writerId);
    }

    private void nextVersion(String key, int version, String status, UUID writerId) {
        jdbc.update(
                """
                INSERT INTO ticket(ticket_id, source_ticket_id, project_id, source, status, title, writer, writer_id,
                    symptoms, root_cause, resolution_steps, scope, version, replaces_ticket_id)
                SELECT ?, source_ticket_id, project_id, 'UPDATE', ?, ?, 'Writer', ?,
                    symptoms, root_cause, resolution_steps, scope, ?, ticket_id
                FROM ticket WHERE source_ticket_id = ? AND version = ?
                """, new UUID(0, ++ticketSequence), status, "Version " + version, writerId, version, key, version - 1);
    }
}
