package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapClosedException;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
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
            "DB_PASSWORD=unused"
        })
@AutoConfigureMockMvc
@Import({TwoTenantDatabases.class, KnowledgeGapCloseIT.Fixtures.class})
class KnowledgeGapCloseIT {

    private static final String PATH = "/api/v1/knowledge-gaps";
    private static final String DOMAIN = "@kg-close-it.test";

    private static final String PM_USER_STR = "552b0000-0000-0000-0000-000000000001";
    private static final String KM_USER_STR = "552b0000-0000-0000-0000-000000000002";
    private static final String RESOLVER_USER_STR = "552b0000-0000-0000-0000-000000000003";

    private static final UUID PM_USER = UUID.fromString(PM_USER_STR);
    private static final UUID KM_USER = UUID.fromString(KM_USER_STR);
    private static final UUID RESOLVER_USER = UUID.fromString(RESOLVER_USER_STR);

    private static final UUID DEPT_A = UUID.fromString("552b0000-0000-0000-0001-000000000001");
    private static final UUID PROJECT_A = UUID.fromString("552b0000-0000-0000-0002-000000000001");

    private static final UUID TOPIC_OPEN_ASSIGNED = UUID.fromString("552b0000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_OPEN_RACE = UUID.fromString("552b0000-0000-0000-0003-000000000002");
    private static final UUID TOPIC_CLOSED_RACE = UUID.fromString("552b0000-0000-0000-0003-000000000003");
    private static final UUID TOPIC_DOUBLE_CLOSE = UUID.fromString("552b0000-0000-0000-0003-000000000004");
    private static final UUID TOPIC_BETA = UUID.fromString("552b0000-0000-0000-0003-000000000099");

    private static final UUID OPEN_SOLUTION_ID = UUID.fromString("552b0000-0000-0000-0004-000000000001");
    private static final UUID HIDDEN_SOLUTION_ID = UUID.fromString("552b0000-0000-0000-0004-000000000002");
    private static final UUID OPEN_WIKI_ID = UUID.fromString("552b0000-0000-0000-0004-000000000003");
    private static final UUID PREV_LINK_ID = UUID.fromString("552b0000-0000-0000-0004-000000000004");

    private static final UUID SIG_1 = UUID.fromString("552b0000-0000-0000-0005-000000000001");
    private static final UUID SIG_2 = UUID.fromString("552b0000-0000-0000-0005-000000000002");

    private static final List<UUID> ALL_ACME_TOPICS =
            List.of(TOPIC_OPEN_ASSIGNED, TOPIC_OPEN_RACE, TOPIC_CLOSED_RACE, TOPIC_DOUBLE_CLOSE);

    private LocalDate dueDate;
    private Instant createdAt;
    private Instant lastSignalAt;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private KnowledgeGapCommandService commandService;

    @Autowired
    private KnowledgeGapTopicRepository topicRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @BeforeEach
    void seed() {
        cleanUp();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        dueDate = LocalDate.now().plusDays(5);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        createdAt = now.minus(Duration.ofDays(10));
        lastSignalAt = now.minus(Duration.ofHours(2));

        acme.update("INSERT INTO department(public_id, name, status) VALUES (?, 'KG Close Alpha', 'ACTIVE')", DEPT_A);
        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGCA', 'ACTIVE')
                """, PROJECT_A, DEPT_A);
        acme.update("""
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'PM Close', 'ACTIVE', now()),
                    (?, ?, 'KM Close', 'ACTIVE', now()),
                    (?, ?, 'Resolver Close', 'ACTIVE', now())
                """, PM_USER, "pm" + DOMAIN, KM_USER, "km" + DOMAIN, RESOLVER_USER, "resolver" + DOMAIN);
        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'KNOWLEDGE_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now())
                """, PM_USER, KM_USER, RESOLVER_USER);
        acme.update("""
                INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES
                    (?, ?, 'PROJECT_MANAGER'),
                    (?, ?, 'MEMBER')
                """, PM_USER, PROJECT_A, RESOLVER_USER, PROJECT_A);

        // 1. Open topic assigned to RESOLVER_USER with non-trivial centre (4, 3, 0, ...) and two signals.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at, created_at)
                VALUES (?, ?, 'VPN disconnects on wake', CAST(? AS vector), 'OPEN', 2, ?, ?, ?, ?, ?, ?)
                """,
                TOPIC_OPEN_ASSIGNED,
                DEPT_A,
                vector(4f, 3f),
                Timestamp.from(lastSignalAt),
                RESOLVER_USER,
                Date.valueOf(dueDate),
                PM_USER,
                Timestamp.from(lastSignalAt),
                Timestamp.from(createdAt));
        insertSignal(acme, SIG_1, "kgc-1", "VPN disconnects after sleep", lastSignalAt, TOPIC_OPEN_ASSIGNED);
        insertSignal(
                acme,
                SIG_2,
                "kgc-2",
                "VPN drops on laptop wake",
                lastSignalAt.minus(Duration.ofHours(1)),
                TOPIC_OPEN_ASSIGNED);

        // 2. Open topic for concurrent close-then-reopen race.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, created_at)
                VALUES (?, ?, 'Race open topic', CAST(? AS vector), 'OPEN', 1, ?, ?, ?, ?)
                """,
                TOPIC_OPEN_RACE,
                DEPT_A,
                vector(1f, 0f),
                Timestamp.from(lastSignalAt),
                RESOLVER_USER,
                Date.valueOf(dueDate),
                Timestamp.from(createdAt));

        // 3. Closed topic for concurrent reopen-then-close race.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date,
                    closed_at, closed_by, link_type, link_id, link_title, created_at)
                VALUES (
                    ?, ?, 'Race closed topic', CAST(? AS vector), 'CLOSED',
                    3, ?, ?, ?, ?, ?, 'SOLUTION', ?, 'Old VPN Guide', ?)
                """,
                TOPIC_CLOSED_RACE,
                DEPT_A,
                vector(1f, 0f),
                Timestamp.from(lastSignalAt),
                RESOLVER_USER,
                Date.valueOf(dueDate),
                Timestamp.from(lastSignalAt),
                PM_USER,
                PREV_LINK_ID,
                Timestamp.from(createdAt));

        // 4. Open topic for concurrent double-close race.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, created_at)
                VALUES (?, ?, 'Double close race topic', CAST(? AS vector), 'OPEN', 1, ?, ?)
                """,
                TOPIC_DOUBLE_CLOSE,
                DEPT_A,
                vector(1f, 0f),
                Timestamp.from(lastSignalAt),
                Timestamp.from(createdAt));

        // 5. Open topic in BETA tenant database for tenant-isolation check.
        TwoTenantDatabases.tenantB()
                .update("""
                        INSERT INTO knowledge_gap_topic (
                            knowledge_gap_topic_id, department_id, title, centre, status,
                            signal_count, last_signal_at, created_at)
                        VALUES (?, NULL, 'Beta tenant open topic', CAST(? AS vector), 'OPEN', 1, ?, ?)
                        """, TOPIC_BETA, vector(1f, 0f), Timestamp.from(lastSignalAt), Timestamp.from(createdAt));
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), ALL_ACME_TOPICS);
        cleanTenant(TwoTenantDatabases.tenantB(), List.of(TOPIC_BETA));
    }

    @Test
    @WithTSolveUser(
            id = RESOLVER_USER_STR,
            email = "resolver@kg-close-it.test",
            fullName = "Resolver Close",
            roles = Role.TICKET_RESOLVER)
    void closesTopicViaPostEndpointAndPreservesAssigneeDueDateSignalsAndCentre_Edge23_AC_005_1_AC_005_2()
            throws Exception {
        String hiddenBody = "{\"linkType\":\"SOLUTION\",\"linkId\":\"" + HIDDEN_SOLUTION_ID + "\"}";
        perform(post(PATH + "/" + TOPIC_OPEN_ASSIGNED + "/close")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(hiddenBody))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_3"))
                .andExpect(jsonPath("$.detail").doesNotExist())
                .andExpect(jsonPath("$.params").isEmpty());

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        assertThat(acme.queryForObject(
                        "SELECT status FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                        String.class,
                        TOPIC_OPEN_ASSIGNED))
                .isEqualTo("OPEN");

        String validBody = "{\"linkType\":\"SOLUTION\",\"linkId\":\"" + OPEN_SOLUTION_ID + "\"}";
        String json = perform(post(PATH + "/" + TOPIC_OPEN_ASSIGNED + "/close")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode body = mapper.readTree(json);

        assertThat(body.get("id").asText()).isEqualTo(TOPIC_OPEN_ASSIGNED.toString());
        assertThat(body.get("status").asText()).isEqualTo("CLOSED");
        assertThat(body.get("closedAt").isNull()).isFalse();
        assertThat(body.get("closedBy").asText()).isEqualTo("Resolver Close");
        assertThat(body.at("/link/type").asText()).isEqualTo("SOLUTION");
        assertThat(body.at("/link/id").asText()).isEqualTo(OPEN_SOLUTION_ID.toString());
        assertThat(body.at("/link/title").asText()).isEqualTo("VPN Reconnect Solution");
        assertThat(body.at("/assignee/id").asText()).isEqualTo(RESOLVER_USER.toString());
        assertThat(body.get("dueDate").asText()).isEqualTo(dueDate.toString());
        assertThat(body.get("overdue").asBoolean()).isFalse();
        assertThat(body.get("signalCount").asInt()).isEqualTo(2);
        assertThat(body.get("examples")).hasSize(2);

        // AC-005.2: persisted assignee, due date, signals and pgvector centre stay untouched.
        Map<String, Object> row = acme.queryForMap(
                "SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_OPEN_ASSIGNED);
        assertThat(row)
                .containsEntry("status", "CLOSED")
                .containsEntry("closed_by", RESOLVER_USER)
                .containsEntry("link_type", "SOLUTION")
                .containsEntry("link_id", OPEN_SOLUTION_ID)
                .containsEntry("link_title", "VPN Reconnect Solution")
                .containsEntry("assignee_id", RESOLVER_USER)
                .containsEntry("signal_count", 2);
        assertThat(((Date) row.get("due_date")).toLocalDate()).isEqualTo(dueDate);
        assertThat(centreComponent(acme, TOPIC_OPEN_ASSIGNED, 1)).isCloseTo(4.0f, within(1e-5f));
        assertThat(centreComponent(acme, TOPIC_OPEN_ASSIGNED, 2)).isCloseTo(3.0f, within(1e-5f));
        assertThat(acme.queryForObject(
                        "SELECT count(*) FROM knowledge_gap_signal WHERE topic_id = ?",
                        Integer.class,
                        TOPIC_OPEN_ASSIGNED))
                .isEqualTo(2);

        // AC-005.4: closing again returns 409 MSG_NEW_KG_2.
        perform(post(PATH + "/" + TOPIC_OPEN_ASSIGNED + "/close")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_KG_2"));

        // Tenant isolation: closing a BETA topic from ACME returns 404 MSG04 and leaves BETA untouched.
        perform(post(PATH + "/" + TOPIC_BETA + "/close")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        assertThat(TwoTenantDatabases.tenantB()
                        .queryForObject(
                                "SELECT status FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                                String.class,
                                TOPIC_BETA))
                .isEqualTo("OPEN");
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-close-it.test",
            fullName = "KM Close",
            roles = Role.KNOWLEDGE_MANAGER)
    void offersNoOtherEndpointOrMethodToSetClosedStatus_AC_005_6() throws Exception {
        // 1. Inspect every mapped endpoint under /api/v1/knowledge-gaps: no DELETE/PATCH, no dismiss/status route,
        // and POST /api/v1/knowledge-gaps/{gapId}/close is the only POST endpoint.
        List<RequestMappingInfo> kgMappings = handlerMapping.getHandlerMethods().keySet().stream()
                .filter(info -> info.getPatternValues().stream().anyMatch(p -> p.startsWith(PATH)))
                .toList();
        assertThat(kgMappings).isNotEmpty();
        for (RequestMappingInfo info : kgMappings) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            assertThat(methods).doesNotContain(RequestMethod.DELETE, RequestMethod.PATCH);
            for (String pattern : info.getPatternValues()) {
                assertThat(pattern.toLowerCase()).doesNotContain("dismiss").doesNotContain("status");
                if (methods.contains(RequestMethod.POST)) {
                    assertThat(pattern).isEqualTo(PATH + "/{gapId}/close");
                }
            }
        }

        // 2. Trying unsupported HTTP methods / dismiss path does not succeed and leaves the topic OPEN.
        perform(delete(PATH + "/" + TOPIC_OPEN_RACE).with(csrf())).andExpect(status().is4xxClientError());
        perform(patch(PATH + "/" + TOPIC_OPEN_RACE)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLOSED\"}"))
                .andExpect(status().is4xxClientError());
        perform(post(PATH + "/" + TOPIC_OPEN_RACE + "/dismiss").with(csrf())).andExpect(status().is4xxClientError());
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject(
                                "SELECT status FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                                String.class,
                                TOPIC_OPEN_RACE))
                .isEqualTo("OPEN");

        // 3. No setter or alternative close/dismiss method exists on KnowledgeGapTopic or KnowledgeGapCommandService.
        List<String> topicPublicMethods = Arrays.stream(KnowledgeGapTopic.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()))
                .map(Method::getName)
                .toList();
        assertThat(topicPublicMethods).noneMatch(name -> name.startsWith("set"));
        assertThat(topicPublicMethods).noneMatch(name -> name.toLowerCase().contains("dismiss"));
        assertThat(Arrays.stream(KnowledgeGapTopic.class.getDeclaredMethods())
                        .filter(m -> Modifier.isPublic(m.getModifiers()))
                        .filter(m -> Arrays.asList(m.getParameterTypes()).contains(GapStatus.class))
                        .toList())
                .isEmpty();

        List<String> commandMethods = Arrays.stream(KnowledgeGapCommandService.class.getDeclaredMethods())
                .map(Method::getName)
                .toList();
        assertThat(commandMethods)
                .contains("close")
                .noneMatch(name -> name.toLowerCase().contains("dismiss")
                        || name.toLowerCase().contains("delete")
                        || name.toLowerCase().contains("status"));
    }

    @Test
    void serialisesConcurrentCloseAndReopenWithRowLockNeverLeavingMixedState_Edge24() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        TSolveUser pm = pmUser();
        Instant reopenAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        // Case A: Close acquires the row lock first; concurrent reopen waits until commit, then reopens cleanly with
        // previousLink = the committed close link and current link cleared.
        CountDownLatch closeLocked = new CountDownLatch(1);
        CountDownLatch allowCloseCommit = new CountDownLatch(1);
        CountDownLatch reopenLocked = new CountDownLatch(1);
        CountDownLatch allowReopenCommit = new CountDownLatch(1);
        CountDownLatch firstCloseLocked = new CountDownLatch(1);
        CountDownLatch allowFirstCloseCommit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> closeTask = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                tx.executeWithoutResult(status -> {
                    commandService.close(
                            pm,
                            TOPIC_OPEN_RACE.toString(),
                            new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, OPEN_SOLUTION_ID));
                    closeLocked.countDown();
                    awaitLatch(allowCloseCommit);
                });
                return null;
            }));

            assertThat(closeLocked.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> reopenTask = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                tx.executeWithoutResult(status -> {
                    KnowledgeGapTopic locked =
                            topicRepository.findByIdForUpdate(TOPIC_OPEN_RACE).orElseThrow();
                    if (locked.getStatus() == GapStatus.CLOSED) {
                        locked.reopen(reopenAt, true);
                        topicRepository.save(locked);
                    }
                });
                return null;
            }));

            awaitRowLockWait(acme);
            allowCloseCommit.countDown();
            closeTask.get(10, TimeUnit.SECONDS);
            reopenTask.get(10, TimeUnit.SECONDS);

            Map<String, Object> afterCaseA = acme.queryForMap(
                    "SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_OPEN_RACE);
            assertThat(afterCaseA)
                    .containsEntry("status", "OPEN")
                    .containsEntry("reopened_at", Timestamp.from(reopenAt))
                    .containsEntry("closed_at", null)
                    .containsEntry("closed_by", null)
                    .containsEntry("link_type", null)
                    .containsEntry("link_id", null)
                    .containsEntry("link_title", null)
                    .containsEntry("previous_link_type", "SOLUTION")
                    .containsEntry("previous_link_id", OPEN_SOLUTION_ID)
                    .containsEntry("previous_link_title", "VPN Reconnect Solution");

            // Case B: Reopen acquires the row lock first on a CLOSED topic; concurrent Close waits until commit,
            // sees the newly OPEN row, and closes cleanly with the new link while preserving previousLink.
            Future<?> reopenFirst = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                tx.executeWithoutResult(status -> {
                    KnowledgeGapTopic locked =
                            topicRepository.findByIdForUpdate(TOPIC_CLOSED_RACE).orElseThrow();
                    locked.reopen(reopenAt, true);
                    topicRepository.saveAndFlush(locked);
                    reopenLocked.countDown();
                    awaitLatch(allowReopenCommit);
                });
                return null;
            }));

            assertThat(reopenLocked.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> closeSecond = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                commandService.close(
                        pm,
                        TOPIC_CLOSED_RACE.toString(),
                        new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, OPEN_WIKI_ID));
                return null;
            }));

            awaitRowLockWait(acme);
            allowReopenCommit.countDown();
            reopenFirst.get(10, TimeUnit.SECONDS);
            closeSecond.get(10, TimeUnit.SECONDS);

            Map<String, Object> afterCaseB = acme.queryForMap(
                    "SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_CLOSED_RACE);
            assertThat(afterCaseB)
                    .containsEntry("status", "CLOSED")
                    .containsEntry("closed_by", PM_USER)
                    .containsEntry("link_type", "WIKI_PAGE")
                    .containsEntry("link_id", OPEN_WIKI_ID)
                    .containsEntry("link_title", "VPN Troubleshooting Wiki")
                    .containsEntry("reopened_at", Timestamp.from(reopenAt))
                    .containsEntry("previous_link_type", "SOLUTION")
                    .containsEntry("previous_link_id", PREV_LINK_ID)
                    .containsEntry("previous_link_title", "Old VPN Guide");
            assertThat(afterCaseB.get("closed_at")).isNotNull();

            // Case C: Two concurrent Close calls on the same OPEN topic — second waits on the row lock and gets 409.
            Future<?> firstClose = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                tx.executeWithoutResult(status -> {
                    commandService.close(
                            pm,
                            TOPIC_DOUBLE_CLOSE.toString(),
                            new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, OPEN_SOLUTION_ID));
                    firstCloseLocked.countDown();
                    awaitLatch(allowFirstCloseCommit);
                });
                return null;
            }));

            assertThat(firstCloseLocked.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> secondClose = pool.submit(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                commandService.close(
                        pm,
                        TOPIC_DOUBLE_CLOSE.toString(),
                        new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, OPEN_WIKI_ID));
                return null;
            }));

            awaitRowLockWait(acme);
            allowFirstCloseCommit.countDown();
            firstClose.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> secondClose.get(10, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(KnowledgeGapClosedException.class);

            Map<String, Object> afterCaseC = acme.queryForMap(
                    "SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_DOUBLE_CLOSE);
            assertThat(afterCaseC)
                    .containsEntry("status", "CLOSED")
                    .containsEntry("link_type", "SOLUTION")
                    .containsEntry("link_id", OPEN_SOLUTION_ID)
                    .containsEntry("link_title", "VPN Reconnect Solution");
        } finally {
            allowCloseCommit.countDown();
            allowReopenCommit.countDown();
            allowFirstCloseCommit.countDown();
            pool.shutdownNow();
        }
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private static TSolveUser pmUser() {
        return new TSolveUser(PM_USER, "pm" + DOMAIN, "PM Close", Set.of(Role.PROJECT_MANAGER));
    }

    private static void awaitRowLockWait(JdbcTemplate db) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer waiting = db.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class);
            assertThat(waiting).isGreaterThanOrEqualTo(1);
        });
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void insertSignal(
            JdbcTemplate db, UUID id, String sourceRef, String text, Instant occurredAt, UUID topicId) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    knowledge_gap_signal_id, kind, source_ref, department_id, text, vector,
                    occurred_at, received_at, topic_id)
                VALUES (?, 'CHATBOT_WEB', ?, ?, ?, CAST(? AS vector), ?, ?, ?)
                """,
                id,
                sourceRef,
                DEPT_A,
                text,
                vector(4f, 3f),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
    }

    private static float centreComponent(JdbcTemplate db, UUID topicId, int oneBasedIndex) {
        Float value = db.queryForObject(
                "SELECT (centre::real[])[" + oneBasedIndex
                        + "] FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                Float.class,
                topicId);
        return value == null ? Float.NaN : value;
    }

    private static String vector(float x, float y) {
        float[] values = new float[GapVectors.DIMENSIONS];
        values[0] = x;
        values[1] = y;
        return GapVectors.literal(values);
    }

    private static void cleanTenant(JdbcTemplate db, List<UUID> topicIds) {
        db.update("DELETE FROM knowledge_gap_signal WHERE source_ref LIKE 'kgc-%'");
        for (UUID topicId : topicIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        db.update(
                "DELETE FROM project_membership WHERE project_id = ? OR user_id IN (?, ?, ?)",
                PROJECT_A,
                PM_USER,
                KM_USER,
                RESOLVER_USER);
        db.update("DELETE FROM project WHERE public_id = ?", PROJECT_A);
        db.update("DELETE FROM user_role WHERE user_id IN (?, ?, ?)", PM_USER, KM_USER, RESOLVER_USER);
        db.update(
                "DELETE FROM app_user WHERE email LIKE ? OR id IN (?, ?, ?)",
                "%" + DOMAIN,
                PM_USER,
                KM_USER,
                RESOLVER_USER);
        db.update("DELETE FROM department WHERE public_id = ?", DEPT_A);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {

        // Primary over KnowledgeGapSolutionLinksAdapter, the production port (Task 23).
        @Bean
        @Primary
        GapSolutionLinks knowledgeGapCloseSolutionLinks() {
            return (accountId, solutionId) ->
                    OPEN_SOLUTION_ID.equals(solutionId) ? Optional.of("VPN Reconnect Solution") : Optional.empty();
        }

        // Primary over KnowledgeGapWikiLinksAdapter, the production port (Task 24).
        @Bean
        @Primary
        GapWikiLinks knowledgeGapCloseWikiLinks() {
            return (accountId, pageId) ->
                    OPEN_WIKI_ID.equals(pageId) ? Optional.of("VPN Troubleshooting Wiki") : Optional.empty();
        }
    }
}
