package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletContext;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.Mergeable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.SmartRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;

/** Review Queue event stream over SSE, signalled by a tenant NOTIFY (STORY-012, KAN-154). */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "tsolve.review.events.heartbeat=PT1S"
        })
// Boot formats deferred diagnostics inside perform(), racing the SSE sender's first header write (BUG-197/289).
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TwoTenantDatabases.class, ReviewQueueEventsIT.WorkspaceAccessConfiguration.class})
@WithTSolveUser(id = ReviewQueueEventsIT.MANAGER_ID, roles = Role.PROJECT_MANAGER)
class ReviewQueueEventsIT {

    static final String MANAGER_ID = "3c1f8a52-7d0e-4b6a-9a11-0d2f6b8e4c71";
    static final String NO_PROJECT_MANAGER_ID = "9a7e2d40-5b3c-4f18-8e6d-1c4a7b9f2e03";
    private static final UUID MANAGER = UUID.fromString(MANAGER_ID);
    private static final UUID NO_PROJECT_MANAGER = UUID.fromString(NO_PROJECT_MANAGER_ID);
    static final String REVOCABLE_ID = "5b2d9c61-3e47-4a80-b1f5-7a6c0d3e8f12";
    static final String REVOCABLE_BETA_ID = "6c3eadb2-4f58-4b91-82a6-8b7d1e4f9a23";
    private static final UUID REVOCABLE = UUID.fromString(REVOCABLE_ID);
    private static final UUID REVOCABLE_BETA = UUID.fromString(REVOCABLE_BETA_ID);
    /** Projects the revocable test accounts still manage; a test removes them to revoke access mid-stream. */
    private static final Map<UUID, Set<UUID>> REVOCABLE_PROJECTS = new ConcurrentHashMap<>();

    private static final UUID OPS = new UUID(0, 710);
    private static final UUID SUPPORT = new UUID(0, 711);
    private static final UUID UNMANAGED = new UUID(0, 712);
    private static final Pattern DATA = Pattern.compile("(?m)^data:([^\n]*)\n");
    private static final long WAIT_MS = 5_000;
    // Heartbeat is PT1S; give loaded CI runners headroom for scheduler delay (BUG-441).
    private static final long HEARTBEAT_WAIT_MS = 15_000;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope workspace;

    private final ObjectMapper json = new ObjectMapper();

    @TestConfiguration(proxyBeanMethods = false)
    static class WorkspaceAccessConfiguration {

        @Bean
        @Primary
        ReviewWorkspaceAccess reviewWorkspaceAccess(TwoTenantDatabases.RoutingTenantScope scope) {
            return new ReviewWorkspaceAccess() {
                @Override
                public Optional<Set<UUID>> managedProjectIds(UUID accountId) {
                    if (!verified(accountId)) {
                        return Optional.empty();
                    }
                    if (accountId.equals(REVOCABLE) || accountId.equals(REVOCABLE_BETA)) {
                        return Optional.of(REVOCABLE_PROJECTS.getOrDefault(accountId, Set.of()));
                    }
                    return Optional.of(accountId.equals(MANAGER) ? Set.of(OPS, SUPPORT) : Set.of());
                }

                @Override
                public Optional<Map<UUID, ProjectAccess>> readableProjects(UUID accountId) {
                    if (!verified(accountId)) {
                        return Optional.empty();
                    }
                    return Optional.of(Map.of(
                            OPS, new ProjectAccess(new Project(OPS, "Operations"), new UUID(0, 810), true),
                            SUPPORT, new ProjectAccess(new Project(SUPPORT, "Support"), new UUID(0, 811), true),
                            UNMANAGED, new ProjectAccess(new Project(UNMANAGED, "Finance"), new UUID(0, 812), false)));
                }

                private boolean verified(UUID accountId) {
                    try {
                        UUID current = scope.currentWorkspaceId();
                        if (accountId.equals(REVOCABLE_BETA)) {
                            return current.equals(TwoTenantDatabases.BETA);
                        }
                        return current.equals(TwoTenantDatabases.ACME)
                                && (accountId.equals(MANAGER)
                                        || accountId.equals(NO_PROJECT_MANAGER)
                                        || accountId.equals(REVOCABLE));
                    } catch (IllegalStateException unbound) {
                        return false;
                    }
                }
            };
        }
    }

    /** An open event stream: the MockMvc response keeps accumulating while the emitter sends. */
    private final class Stream {
        private final MvcResult result;

        Stream(MvcResult result) {
            this.result = result;
        }

        String body() throws Exception {
            return result.getResponse().getContentAsString();
        }

        List<JsonNode> events() throws Exception {
            List<JsonNode> events = new ArrayList<>();
            Matcher matcher = DATA.matcher(body());
            while (matcher.find()) {
                events.add(json.readTree(matcher.group(1).trim()));
            }
            return events;
        }

        int eventNames() throws Exception {
            return body().split("event:\\s*queue-changed", -1).length - 1;
        }

        void awaitHeartbeat() throws Exception {
            awaitUntil(() -> body().contains(":hb"), HEARTBEAT_WAIT_MS);
        }

        void awaitOpen() throws InterruptedException {
            ((OpeningResponse) result.getResponse()).awaitOpen();
        }

        void awaitCompleted() throws Exception {
            // MockMvc dispatches the async result on completion; it does not automatically clear asyncStarted.
            var dispatched = new CountDownLatch(1);
            ((MockAsyncContext) result.getRequest().getAsyncContext()).addDispatchHandler(dispatched::countDown);
            awaitUntil(() -> dispatched.getCount() == 0);
        }

        void awaitEventFor(UUID project) throws Exception {
            awaitUntil(() -> events().stream()
                    .anyMatch(e -> project.toString().equals(e.path("projectId").asText())));
        }

        List<String> projectIds() throws Exception {
            return events().stream().map(e -> e.path("projectId").asText()).toList();
        }
    }

    static RequestBuilder openingRequest(MockHttpServletRequestBuilder delegate, OpeningResponse response) {
        return new OpeningRequest(delegate, response);
    }

    /** MockMvc selects the response before postProcessRequest runs, so install it during buildRequest. */
    private static final class OpeningRequest implements RequestBuilder, Mergeable, SmartRequestBuilder {
        private final MockHttpServletRequestBuilder delegate;
        private final OpeningResponse response;

        private OpeningRequest(MockHttpServletRequestBuilder delegate, OpeningResponse response) {
            this.delegate = delegate;
            this.response = response;
        }

        @Override
        public boolean isMergeEnabled() {
            return true;
        }

        @Override
        public Object merge(Object parent) {
            delegate.merge(parent);
            return this;
        }

        @Override
        public MockHttpServletRequest buildRequest(ServletContext servletContext) {
            var request = delegate.buildRequest(servletContext);
            request.setAsyncSupported(true);
            request.setAsyncContext(new MockAsyncContext(request, response));
            return request;
        }

        @Override
        public MockHttpServletRequest postProcessRequest(MockHttpServletRequest request) {
            return delegate.postProcessRequest(request);
        }
    }

    /** The initial SSE flush signals readiness without waiting for the heartbeat scheduler (BUG-186). */
    static class OpeningResponse extends MockHttpServletResponse {
        private final CountDownLatch opened = new CountDownLatch(1);

        @Override
        public void flushBuffer() {
            super.flushBuffer();
            if (new String(getContentAsByteArray(), StandardCharsets.UTF_8).contains(":open\n\n")) {
                opened.countDown();
            }
        }

        void awaitOpen() throws InterruptedException {
            assertThat(opened.await(WAIT_MS, TimeUnit.MILLISECONDS))
                    .as("initial SSE :open flush")
                    .isTrue();
        }
    }

    private interface Condition {
        boolean holds() throws Exception;
    }

    private static void awaitUntil(Condition condition) throws Exception {
        awaitUntil(condition, WAIT_MS);
    }

    private static void awaitUntil(Condition condition, long waitMs) throws Exception {
        long deadline = System.currentTimeMillis() + waitMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.holds()) {
                return;
            }
            Thread.sleep(50);
        }
        assertThat(condition.holds()).as("condition within %d ms", waitMs).isTrue();
    }

    /** Backends of the database that sit on the Review Queue LISTEN. */
    private static int listenSessions(JdbcTemplate db) {
        return db.queryForObject(
                "select count(*) from pg_stat_activity where datname = current_database() and query = 'LISTEN review_queue'",
                Integer.class);
    }

    /** Opens the stream as the default manager in ACME and waits until the listener is surely attached. */
    private Stream openReady() throws Exception {
        Stream stream = open();
        stream.awaitOpen();
        return stream;
    }

    private Stream open() throws Exception {
        return open(TwoTenantDatabases.ACME);
    }

    private Stream open(UUID workspaceId) throws Exception {
        var response = new OpeningResponse();
        ResultActions actions = inWorkspace(
                workspaceId,
                openingRequest(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM), response));
        actions.andExpect(request().asyncStarted());
        return new Stream(actions.andReturn());
    }

    @Test
    void streamOpensAsEventStreamAndSendsHeartbeats_AC_012_1_BUG_241_BUG_441() throws Exception {
        Stream stream = open();
        // asyncStarted is true before the first write commits the headers, so the type is read after the heartbeat.
        stream.awaitHeartbeat();
        assertThat(stream.result.getResponse().getContentType()).startsWith("text/event-stream");
        int first = countOf(stream.body(), ":hb");
        awaitUntil(() -> countOf(stream.body(), ":hb") > first, HEARTBEAT_WAIT_MS);
        assertThat(stream.eventNames()).isZero();
    }

    @Test
    void ticketEnteringPendingReviewSendsQueueChanged_AC_012_2() throws Exception {
        Stream stream = openReady();
        UUID ticket = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-IN-" + tag(), "PENDING_REVIEW");
        long start = System.currentTimeMillis();
        stream.awaitEventFor(OPS);
        assertThat(System.currentTimeMillis() - start).isLessThan(WAIT_MS);
        assertThat(stream.body()).contains("event:queue-changed");
        clean(ticket);
    }

    @Test
    void ticketUpdatedToPendingReviewSendsQueueChanged_AC_012_2() throws Exception {
        UUID ticket = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-UP-" + tag(), "REJECTED");
        Stream stream = openReady();
        TwoTenantDatabases.tenantA().update("update ticket set status = 'PENDING_REVIEW' where ticket_id = ?", ticket);
        stream.awaitEventFor(SUPPORT);
        assertThat(stream.projectIds()).containsExactly(SUPPORT.toString());
        clean(ticket);
    }

    @Test
    void decisionMovingTicketOutOfPendingReviewSendsQueueChanged_AC_012_2() throws Exception {
        // ticket_decision.reviewer_id references app_user, so the deciding manager must exist.
        TwoTenantDatabases.tenantA()
                .update(
                        "insert into app_user (id, email, status, created_at) values (?, 'events-manager@example.test', 'ACTIVE', now()) on conflict (id) do nothing",
                        MANAGER);
        UUID ticket = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-OUT-" + tag(), "PENDING_REVIEW");
        Stream stream = openReady();
        inAcme(post("/api/v1/reviews/request-changes")
                        .with(csrf())
                        .contentType("application/json")
                        .content("{\"ticketIds\":[\"" + ticket + "\"],\"comment\":\"Attach the log\"}"))
                .andExpect(status().isOk());
        stream.awaitEventFor(OPS);
        assertThat(stream.projectIds()).containsExactly(OPS.toString());
        clean(ticket);
    }

    @Test
    void edge1_ticketMovedToAnotherProjectWhilePendingNotifiesNewAndOldProject_AC_012_2() throws Exception {
        UUID ticket = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-MV-" + tag(), "PENDING_REVIEW");
        Stream stream = openReady();
        TwoTenantDatabases.tenantA().update("update ticket set project_id = ? where ticket_id = ?", SUPPORT, ticket);
        stream.awaitEventFor(OPS);
        stream.awaitEventFor(SUPPORT);
        assertThat(stream.projectIds()).containsExactlyInAnyOrder(OPS.toString(), SUPPORT.toString());
        clean(ticket);
    }

    @Test
    void edge2_noEventForAnUnmanagedProject_AC_012_3() throws Exception {
        Stream stream = openReady();
        UUID hidden = ticket(TwoTenantDatabases.tenantA(), UNMANAGED, "EVT-UM-" + tag(), "PENDING_REVIEW");
        UUID sentinel = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-UMS-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(OPS);
        assertThat(stream.projectIds()).containsExactly(OPS.toString());
        clean(hidden);
        clean(sentinel);
    }

    @Test
    void edge3_noEventForAChangeInAnotherWorkspace_AC_012_3() throws Exception {
        Stream stream = openReady();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        UUID other = ticket(beta, OPS, "EVT-BETA-" + tag(), "PENDING_REVIEW");
        UUID sentinel = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-BS-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(SUPPORT);
        assertThat(stream.projectIds()).containsExactly(SUPPORT.toString());
        beta.update("delete from ticket where ticket_id = ?", other);
        clean(sentinel);
    }

    @Test
    void edge4_rolledBackTransactionSendsNothing_AC_012_3() throws Exception {
        Stream stream = openReady();
        TransactionTemplate tx = new TransactionTemplate(
                new DataSourceTransactionManager(TwoTenantDatabases.tenantA().getDataSource()));
        tx.executeWithoutResult(status -> {
            JdbcTemplate acme = new JdbcTemplate(TwoTenantDatabases.tenantA().getDataSource());
            ticket(acme, OPS, "EVT-RB-" + tag(), "PENDING_REVIEW");
            status.setRollbackOnly();
        });
        UUID sentinel = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-RBS-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(SUPPORT);
        assertThat(stream.projectIds()).containsExactly(SUPPORT.toString());
        clean(sentinel);
    }

    @Test
    void edge5_transactionChangingSeveralTicketsOfOneProjectSendsOneEvent_AC_012_3() throws Exception {
        Stream stream = openReady();
        List<UUID> created = new ArrayList<>();
        TransactionTemplate tx = new TransactionTemplate(
                new DataSourceTransactionManager(TwoTenantDatabases.tenantA().getDataSource()));
        tx.executeWithoutResult(status -> {
            JdbcTemplate acme = new JdbcTemplate(TwoTenantDatabases.tenantA().getDataSource());
            for (int i = 0; i < 3; i++) {
                created.add(ticket(acme, OPS, "EVT-BATCH-" + i + "-" + tag(), "PENDING_REVIEW"));
            }
        });
        UUID sentinel = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-BATS-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(SUPPORT);
        assertThat(stream.projectIds()).containsExactlyInAnyOrder(OPS.toString(), SUPPORT.toString());
        assertThat(stream.eventNames()).isEqualTo(2);
        created.forEach(this::clean);
        clean(sentinel);
    }

    @Test
    void edge6_payloadCarriesOnlyTheProjectId_AC_012_3() throws Exception {
        Stream stream = openReady();
        UUID ticket = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-PAY-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(OPS);
        JsonNode event = stream.events().get(0);
        assertThat(event.fieldNames()).toIterable().containsExactly("projectId");
        assertThat(stream.body())
                .doesNotContain("Login fails")
                .doesNotContain("Restart")
                .doesNotContain(ticket.toString());
        clean(ticket);
    }

    @Test
    @WithTSolveUser(id = REVOCABLE_BETA_ID, roles = Role.PROJECT_MANAGER)
    void edge7_lastUnsubscribeClosesTheListenerConnection_AC_012_1() throws Exception {
        REVOCABLE_PROJECTS.put(REVOCABLE_BETA, Set.of(OPS));
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        assertThat(listenSessions(beta)).isZero();
        Stream stream = open(TwoTenantDatabases.BETA);
        stream.awaitOpen();
        assertThat(listenSessions(beta)).isEqualTo(1);

        REVOCABLE_PROJECTS.remove(REVOCABLE_BETA); // the stream ends at its next heartbeat: last subscriber leaves
        awaitUntil(() -> listenSessions(beta) == 0);
    }

    @Test
    void edge8_listenerReconnectResyncsEveryProjectOfTheStream_AC_012_2_BUG_238() throws Exception {
        Stream stream = openReady();
        assertThat(stream.eventNames()).isZero();
        TwoTenantDatabases.tenantA()
                .queryForList("select pg_terminate_backend(pid) from pg_stat_activity"
                        + " where datname = current_database() and query = 'LISTEN review_queue'");
        awaitUntil(() -> stream.projectIds().containsAll(List.of(OPS.toString(), SUPPORT.toString())), 15_000);
    }

    @Test
    @WithTSolveUser(id = REVOCABLE_ID, roles = Role.PROJECT_MANAGER)
    void edge9_projectNoLongerManagedStopsEventsAfterTheNextHeartbeat_AC_012_3() throws Exception {
        REVOCABLE_PROJECTS.put(REVOCABLE, Set.of(OPS, SUPPORT));
        Stream stream = openReady();
        REVOCABLE_PROJECTS.put(REVOCABLE, Set.of(OPS));
        int beats = countOf(stream.body(), ":hb");
        awaitUntil(() -> countOf(stream.body(), ":hb") >= beats + 2); // a heartbeat after the change re-read it
        UUID gone = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-RV-" + tag(), "PENDING_REVIEW");
        UUID sentinel = ticket(TwoTenantDatabases.tenantA(), OPS, "EVT-RVS-" + tag(), "PENDING_REVIEW");
        stream.awaitEventFor(OPS);
        assertThat(stream.projectIds()).containsExactly(OPS.toString());

        REVOCABLE_PROJECTS.remove(REVOCABLE);
        stream.awaitCompleted();
        int atEnd = countOf(stream.body(), ":hb");
        Thread.sleep(100);
        assertThat(countOf(stream.body(), ":hb")).isEqualTo(atEnd);
        clean(gone);
        clean(sentinel);
    }

    @Test
    @WithTSolveUser(id = REVOCABLE_ID, roles = Role.PROJECT_MANAGER)
    void edge11_projectGrantedMidStreamReceivesEvents_AC_012_2_BUG_172() throws Exception {
        REVOCABLE_PROJECTS.put(REVOCABLE, Set.of(OPS));
        Stream stream = openReady();
        UUID created = null;
        try {
            REVOCABLE_PROJECTS.put(REVOCABLE, Set.of(OPS, SUPPORT));
            int beats = countOf(stream.body(), ":hb");
            awaitUntil(() -> countOf(stream.body(), ":hb") >= beats + 2);
            created = ticket(TwoTenantDatabases.tenantA(), SUPPORT, "EVT-GRANT-" + tag(), "PENDING_REVIEW");
            stream.awaitEventFor(SUPPORT);
        } finally {
            REVOCABLE_PROJECTS.remove(REVOCABLE);
            stream.awaitCompleted();
            if (created != null) {
                clean(created);
            }
        }
    }

    @Test
    @WithAnonymousUser
    void deniesAnonymousCallers_AC_012_4() throws Exception {
        inAcme(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithTSolveUser(id = MANAGER_ID, roles = Role.EMPLOYEE)
    void deniesCallersWithoutProjectManager_AC_012_4() throws Exception {
        inAcme(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithTSolveUser(id = NO_PROJECT_MANAGER_ID, roles = Role.PROJECT_MANAGER)
    void deniesManagerWithoutManagedProjects_AC_012_4() throws Exception {
        inAcme(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden());
    }

    @Test
    void deniesUnverifiedWorkspaceAccount_AC_012_4() throws Exception {
        mvc.perform(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isForbidden());
        workspace.runIn(TwoTenantDatabases.BETA, () -> {
            try {
                return mvc.perform(get("/api/v1/review-queue/events").accept(MediaType.TEXT_EVENT_STREAM))
                        .andExpect(status().isForbidden());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private ResultActions inAcme(RequestBuilder request) {
        return inWorkspace(TwoTenantDatabases.ACME, request);
    }

    private ResultActions inWorkspace(UUID workspaceId, RequestBuilder request) {
        return workspace.runIn(workspaceId, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private static int countOf(String text, String needle) {
        return text.split(Pattern.quote(needle), -1).length - 1;
    }

    private static String tag() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private void clean(UUID ticket) {
        TwoTenantDatabases.tenantA().update("delete from ticket_decision where ticket_id = ?", ticket);
        TwoTenantDatabases.tenantA().update("delete from ticket where ticket_id = ?", ticket);
    }

    private static UUID ticket(JdbcTemplate db, UUID project, String key, String status) {
        return db.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, writer, title, symptoms,
                                    root_cause, resolution_steps, scope)
                values (?, ?, 'SOLUTION_FORM', ?, 'Minh Tran', 'Login fails', 'Error', 'Token', 'Restart', 'Users')
                returning ticket_id
                """, UUID.class, key, project, status);
    }
}
