package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;

/** Two people start Update Solution on one Ticket at once: one wins, one gets 409 (AC-013.4, T2). */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0"
        })
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
@WithTSolveUser(id = UpdateSolutionRaceIT.WRITER, roles = Role.TICKET_RESOLVER)
class UpdateSolutionRaceIT {

    static final String WRITER = "00000000-0036-4000-8000-000000000021";
    private static final UUID WRITER_ID = UUID.fromString(WRITER);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, 'Race Writer', 'ACTIVE', now())",
                WRITER_ID,
                WRITER + "@example.test");
        db.update("insert into user_role(user_id, role, assigned_at) values (?, 'TICKET_RESOLVER', now())", WRITER_ID);
    }

    @Test
    void twoStartsAtOnceGiveOneCreatedAndOneConflictAndOneDraft_AC_013_4() throws Exception {
        Long departmentKey = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Race IT " + UUID.randomUUID());
        UUID project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "Z" + project.toString().substring(0, 12),
                project);
        UUID old = db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, root_cause, resolution_steps,
                                   writer_id)
                values (?, ?, 'MANUAL', 'NEEDS_UPDATE', 'Login restored', 'Token', 'Refresh token', ?)
                returning ticket_id
                """, UUID.class, "KAN-" + UUID.randomUUID(), project, WRITER_ID);

        SecurityContext context = SecurityContextHolder.getContext();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<Integer> start = () -> {
            SecurityContextHolder.setContext(context);
            try {
                ready.countDown();
                go.await();
                return scope.runIn(TwoTenantDatabases.ACME, () -> {
                    try {
                        return mvc.perform(post("/api/v1/tickets/{id}/versions", old)
                                        .with(csrf()))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    } catch (Exception error) {
                        throw new AssertionError(error);
                    }
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(start);
            Future<Integer> second = pool.submit(start);
            ready.await();
            go.countDown();
            List<Integer> statuses = new ArrayList<>(List.of(first.get(), second.get()));
            statuses.sort(Integer::compare);
            assertThat(statuses).containsExactly(201, 409);
        } finally {
            pool.shutdownNow();
        }

        assertThat(db.queryForObject("select count(*) from ticket where replaces_ticket_id = ?", Integer.class, old))
                .isEqualTo(1);
        assertThat(db.queryForObject("select status from ticket where ticket_id = ?", String.class, old))
                .isEqualTo("UNPUBLISHED");
        assertThat(db.queryForObject(
                        "select count(*) from ticket_decision where ticket_id = ? and decision = 'UNPUBLISH'",
                        Integer.class,
                        old))
                .isEqualTo(1);
    }
}
