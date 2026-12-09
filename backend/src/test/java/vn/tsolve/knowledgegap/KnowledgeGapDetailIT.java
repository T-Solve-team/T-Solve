package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.repository.GapVectors;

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
@Import(TwoTenantDatabases.class)
class KnowledgeGapDetailIT {

    private static final String PATH = "/api/v1/knowledge-gaps";
    private static final String DOMAIN = "@kg-detail-it.test";

    private static final String PM_USER_STR = "55280000-0000-0000-0000-000000000001";
    private static final String KM_USER_STR = "55280000-0000-0000-0000-000000000002";
    private static final String RESOLVER_USER_STR = "55280000-0000-0000-0000-000000000003";
    private static final String CLOSER_EMAIL_ONLY_STR = "55280000-0000-0000-0000-000000000004";
    private static final String ADMIN_USER_STR = "55280000-0000-0000-0000-000000000005";

    private static final UUID PM_USER = UUID.fromString(PM_USER_STR);
    private static final UUID KM_USER = UUID.fromString(KM_USER_STR);
    private static final UUID RESOLVER_USER = UUID.fromString(RESOLVER_USER_STR);
    private static final UUID CLOSER_EMAIL_ONLY = UUID.fromString(CLOSER_EMAIL_ONLY_STR);
    private static final UUID ADMIN_USER = UUID.fromString(ADMIN_USER_STR);

    private static final UUID DEPT_A = UUID.fromString("55280000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("55280000-0000-0000-0001-000000000002");

    private static final UUID PROJECT_A = UUID.fromString("55280000-0000-0000-0002-000000000001");
    private static final UUID PROJECT_B = UUID.fromString("55280000-0000-0000-0002-000000000002");

    private static final UUID TOPIC_CLOSED_DEPT_A = UUID.fromString("55280000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_REOPENED_NO_DEPT = UUID.fromString("55280000-0000-0000-0003-000000000002");
    private static final UUID TOPIC_DEPT_B_HIDDEN = UUID.fromString("55280000-0000-0000-0003-000000000003");
    private static final UUID TOPIC_BETA = UUID.fromString("55280000-0000-0000-0003-000000000099");
    private static final UUID UNKNOWN_TOPIC = UUID.fromString("55280000-0000-0000-0003-999999999999");

    private static final UUID SOLUTION_LINK_ID = UUID.fromString("55280000-0000-0000-0004-000000000001");
    private static final UUID WIKI_PREV_LINK_ID = UUID.fromString("55280000-0000-0000-0004-000000000002");

    // Fixed signal UUIDs so ties on occurred_at break deterministically by id DESC (SIG_TIE_HIGH before SIG_TIE_LOW).
    private static final UUID SIG_NEWEST_ISSUE = UUID.fromString("55280000-0000-0000-0005-000000000007");
    private static final UUID SIG_TIE_HIGH = UUID.fromString("55280000-0000-0000-0005-000000000006");
    private static final UUID SIG_TIE_LOW = UUID.fromString("55280000-0000-0000-0005-000000000005");
    private static final UUID SIG_FOURTH_ISSUE = UUID.fromString("55280000-0000-0000-0005-000000000004");
    private static final UUID SIG_FIFTH_WEB = UUID.fromString("55280000-0000-0000-0005-000000000003");
    private static final UUID SIG_SIXTH_OLD = UUID.fromString("55280000-0000-0000-0005-000000000002");
    private static final UUID SIG_SEVENTH_OLD = UUID.fromString("55280000-0000-0000-0005-000000000001");
    private static final UUID SIG_UNGROUPED = UUID.fromString("55280000-0000-0000-0005-000000000099");
    private static final UUID SIG_REOPENED_1 = UUID.fromString("55280000-0000-0000-0005-000000000010");

    private static final List<UUID> ALL_ACME_TOPICS =
            List.of(TOPIC_CLOSED_DEPT_A, TOPIC_REOPENED_NO_DEPT, TOPIC_DEPT_B_HIDDEN);

    private Instant baseNow;
    private Instant createdAt;
    private Instant closedAt;
    private Instant reopenedAt;
    private Instant t1Newest;
    private Instant t2Tie;
    private Instant t4;
    private Instant t5;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void seed() {
        cleanUp();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        baseNow = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        createdAt = baseNow.minus(Duration.ofDays(50));
        closedAt = baseNow.minus(Duration.ofHours(6));
        reopenedAt = baseNow.minus(Duration.ofHours(3));
        t1Newest = baseNow.minus(Duration.ofDays(1));
        t2Tie = baseNow.minus(Duration.ofDays(2));
        t4 = baseNow.minus(Duration.ofDays(4));
        t5 = baseNow.minus(Duration.ofDays(5));
        Instant old40 = baseNow.minus(Duration.ofDays(40));
        Instant old45 = baseNow.minus(Duration.ofDays(45));

        acme.update("""
                INSERT INTO department(public_id, name, status) VALUES
                    (?, 'KG Detail Alpha', 'ACTIVE'),
                    (?, 'KG Detail Beta', 'ACTIVE')
                """, DEPT_A, DEPT_B);

        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGDA', 'ACTIVE'),
                       (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGDB', 'ACTIVE')
                """, PROJECT_A, DEPT_A, PROJECT_B, DEPT_B);

        acme.update(
                """
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'PM Detail', 'ACTIVE', now()),
                    (?, ?, 'KM Detail', 'ACTIVE', now()),
                    (?, ?, 'Resolver Detail', 'ACTIVE', now()),
                    (?, ?, NULL, 'ACTIVE', now()),
                    (?, ?, 'Admin Detail', 'ACTIVE', now())
                """,
                PM_USER,
                "pm" + DOMAIN,
                KM_USER,
                "km" + DOMAIN,
                RESOLVER_USER,
                "resolver" + DOMAIN,
                CLOSER_EMAIL_ONLY,
                "closer" + DOMAIN,
                ADMIN_USER,
                "admin" + DOMAIN);

        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'KNOWLEDGE_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now()),
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'ADMIN', now())
                """, PM_USER, KM_USER, RESOLVER_USER, CLOSER_EMAIL_ONLY, ADMIN_USER);

        // PM manages PROJECT_A (DEPT_A) and is only a MEMBER of PROJECT_B (DEPT_B).
        acme.update("""
                INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES
                    (?, ?, 'PROJECT_MANAGER'),
                    (?, ?, 'MEMBER'),
                    (?, ?, 'MEMBER')
                """, PM_USER, PROJECT_A, PM_USER, PROJECT_B, RESOLVER_USER, PROJECT_A);

        // 1. CLOSED topic in DEPT_A, assigned to RESOLVER_USER, closed by CLOSER_EMAIL_ONLY, SOLUTION link, 7 signals.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date,
                    closed_at, closed_by, link_type, link_id, link_title, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'CLOSED', ?, ?, ?, ?, ?, ?, 'SOLUTION', ?, ?, ?)
                """,
                TOPIC_CLOSED_DEPT_A,
                DEPT_A,
                "VPN drops on reconnect",
                unitVector(),
                7,
                Timestamp.from(t1Newest),
                RESOLVER_USER,
                Date.valueOf(LocalDate.now().minusDays(2)),
                Timestamp.from(closedAt),
                CLOSER_EMAIL_ONLY,
                SOLUTION_LINK_ID,
                "VPN Reconnect Solution",
                Timestamp.from(createdAt));

        insertSignal(
                acme,
                SIG_NEWEST_ISSUE,
                "ISSUE",
                "KGDA-107",
                DEPT_A,
                "VPN drops after sleep",
                t1Newest,
                TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme,
                SIG_TIE_HIGH,
                "CHATBOT_JIRA_APP",
                "kgd-ans-6",
                DEPT_A,
                "Jira app VPN question",
                t2Tie,
                TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme, SIG_TIE_LOW, "CHATBOT_WEB", "kgd-ans-5", DEPT_A, "Web VPN question", t2Tie, TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme, SIG_FOURTH_ISSUE, "ISSUE", "KGDA-104", DEPT_A, "Split tunnel broken", t4, TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme, SIG_FIFTH_WEB, "CHATBOT_WEB", "kgd-ans-3", DEPT_A, "VPN token expired", t5, TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme, SIG_SIXTH_OLD, "ISSUE", "KGDA-102", DEPT_A, "Sixth older example", old40, TOPIC_CLOSED_DEPT_A);
        insertSignal(
                acme,
                SIG_SEVENTH_OLD,
                "CHATBOT_WEB",
                "kgd-ans-1",
                DEPT_A,
                "Seventh oldest example",
                old45,
                TOPIC_CLOSED_DEPT_A);
        // Newer ungrouped signal must NEVER appear in examples or counts (AC-002.9).
        insertSignal(acme, SIG_UNGROUPED, "ISSUE", "KGDA-999", DEPT_A, "Ungrouped signal leak check", baseNow, null);

        // 2. OPEN reopened topic with No Department and previous WIKI_PAGE link.
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, reopened_at,
                    previous_link_type, previous_link_id, previous_link_title, created_at)
                VALUES (?, NULL, ?, CAST(? AS vector), 'OPEN', 3, ?, ?, 'WIKI_PAGE', ?, ?, ?)
                """,
                TOPIC_REOPENED_NO_DEPT,
                "General onboarding badge issue",
                unitVector(),
                Timestamp.from(t1Newest),
                Timestamp.from(reopenedAt),
                WIKI_PREV_LINK_ID,
                "Badge Setup Wiki",
                Timestamp.from(createdAt));
        insertSignal(
                acme,
                SIG_REOPENED_1,
                "CHATBOT_WEB",
                "kgd-reopen-1",
                null,
                "Badge reader blinks red",
                t1Newest,
                TOPIC_REOPENED_NO_DEPT);

        // 3. Unassigned OPEN topic in DEPT_B (outside PM_USER's scope).
        acme.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'OPEN', 1, ?, ?)
                """,
                TOPIC_DEPT_B_HIDDEN,
                DEPT_B,
                "Secret Beta Department Topic",
                unitVector(),
                Timestamp.from(t1Newest),
                Timestamp.from(createdAt));

        // 4. Topic in BETA workspace (different tenant database).
        TwoTenantDatabases.tenantB()
                .update(
                        """
                        INSERT INTO knowledge_gap_topic (
                            knowledge_gap_topic_id, department_id, title, centre, status,
                            signal_count, last_signal_at, created_at)
                        VALUES (?, NULL, ?, CAST(? AS vector), 'OPEN', 1, ?, ?)
                        """,
                        TOPIC_BETA,
                        "Secret Beta Tenant Topic",
                        unitVector(),
                        Timestamp.from(t1Newest),
                        Timestamp.from(createdAt));
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), ALL_ACME_TOPICS);
        cleanTenant(TwoTenantDatabases.tenantB(), List.of(TOPIC_BETA));
    }

    @Test
    @WithTSolveUser(
            id = PM_USER_STR,
            email = "pm@kg-detail-it.test",
            fullName = "PM Detail",
            roles = Role.PROJECT_MANAGER)
    void returnsDetailWithFiveNewestGroupedExamplesCloserNameAndSolutionLink_AC_003_5() throws Exception {
        JsonNode body = okBody(get(PATH + "/" + TOPIC_CLOSED_DEPT_A));

        assertThat(body.get("id").asText()).isEqualTo(TOPIC_CLOSED_DEPT_A.toString());
        assertThat(body.get("title").asText()).isEqualTo("VPN drops on reconnect");
        assertThat(body.at("/department/id").asText()).isEqualTo(DEPT_A.toString());
        assertThat(body.at("/department/name").asText()).isEqualTo("KG Detail Alpha");
        assertThat(body.get("status").asText()).isEqualTo("CLOSED");
        assertThat(body.get("reopened").asBoolean()).isFalse();
        assertThat(body.get("signalCount").asInt()).isEqualTo(7);
        assertThat(body.get("signalCountLast30Days").asInt()).isEqualTo(5);
        assertThat(Instant.parse(body.get("lastSignalAt").asText())).isEqualTo(t1Newest);
        assertThat(body.at("/assignee/id").asText()).isEqualTo(RESOLVER_USER.toString());
        assertThat(body.at("/assignee/name").asText()).isEqualTo("Resolver Detail");
        assertThat(body.get("overdue").asBoolean()).isFalse();
        assertThat(Instant.parse(body.get("createdAt").asText())).isEqualTo(createdAt);
        assertThat(Instant.parse(body.get("closedAt").asText())).isEqualTo(closedAt);
        assertThat(body.get("closedBy").asText()).isEqualTo("closer" + DOMAIN);
        assertThat(body.at("/link/type").asText()).isEqualTo("SOLUTION");
        assertThat(body.at("/link/id").asText()).isEqualTo(SOLUTION_LINK_ID.toString());
        assertThat(body.at("/link/title").asText()).isEqualTo("VPN Reconnect Solution");
        assertThat(body.get("reopenedAt").isNull()).isTrue();
        assertThat(body.get("previousLink").isNull()).isTrue();

        JsonNode examples = body.get("examples");
        assertThat(examples.isArray()).isTrue();
        assertThat(examples).hasSize(5);

        // Ordered by occurredAt DESC, then id DESC; 6th/7th older signals and ungrouped signal excluded.
        assertExample(examples.get(0), "VPN drops after sleep", "ISSUE", t1Newest, "KGDA-107");
        assertExample(examples.get(1), "Jira app VPN question", "CHATBOT_JIRA_APP", t2Tie, null);
        assertExample(examples.get(2), "Web VPN question", "CHATBOT_WEB", t2Tie, null);
        assertExample(examples.get(3), "Split tunnel broken", "ISSUE", t4, "KGDA-104");
        assertExample(examples.get(4), "VPN token expired", "CHATBOT_WEB", t5, null);
        assertThat(body.toString())
                .doesNotContain("Sixth older example")
                .doesNotContain("Seventh oldest example")
                .doesNotContain("Ungrouped signal leak check");
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-detail-it.test",
            fullName = "KM Detail",
            roles = Role.KNOWLEDGE_MANAGER)
    void returnsReopenedNoDepartmentTopicDetailWithPreviousWikiLink_AC_003_5() throws Exception {
        JsonNode body = okBody(get(PATH + "/" + TOPIC_REOPENED_NO_DEPT));

        assertThat(body.get("id").asText()).isEqualTo(TOPIC_REOPENED_NO_DEPT.toString());
        assertThat(body.get("department").isNull()).isTrue();
        assertThat(body.get("status").asText()).isEqualTo("OPEN");
        assertThat(body.get("reopened").asBoolean()).isTrue();
        assertThat(Instant.parse(body.get("reopenedAt").asText())).isEqualTo(reopenedAt);
        assertThat(body.at("/previousLink/type").asText()).isEqualTo("WIKI_PAGE");
        assertThat(body.at("/previousLink/id").asText()).isEqualTo(WIKI_PREV_LINK_ID.toString());
        assertThat(body.at("/previousLink/title").asText()).isEqualTo("Badge Setup Wiki");
        assertThat(body.get("closedAt").isNull()).isTrue();
        assertThat(body.get("closedBy").isNull()).isTrue();
        assertThat(body.get("link").isNull()).isTrue();
        assertThat(body.get("assignee").isNull()).isTrue();
        assertThat(body.get("examples")).hasSize(1);
    }

    @Test
    @WithTSolveUser(
            id = RESOLVER_USER_STR,
            email = "resolver@kg-detail-it.test",
            fullName = "Resolver Detail",
            roles = Role.TICKET_RESOLVER)
    void allowsAssignedResolverToReadOwnAssignedTopicAndHidesOthersWith404_AC_003_5_AC_003_9() throws Exception {
        JsonNode own = okBody(get(PATH + "/" + TOPIC_CLOSED_DEPT_A));
        assertThat(own.get("id").asText()).isEqualTo(TOPIC_CLOSED_DEPT_A.toString());

        perform(get(PATH + "/" + TOPIC_REOPENED_NO_DEPT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser(
            id = PM_USER_STR,
            email = "pm@kg-detail-it.test",
            fullName = "PM Detail",
            roles = Role.PROJECT_MANAGER)
    void returnsIdentical404Msg04BodyForOtherScopeUnknownUuidAndNonUuid_Edge14_AC_003_9() throws Exception {
        String otherScopePath = PATH + "/" + TOPIC_DEPT_B_HIDDEN;
        String unknownUuidPath = PATH + "/" + UNKNOWN_TOPIC;
        String nonUuidPath = PATH + "/abc";
        String otherTenantPath = PATH + "/" + TOPIC_BETA;

        JsonNode otherScopeRaw = notFoundBody(otherScopePath);
        JsonNode unknownUuidRaw = notFoundBody(unknownUuidPath);
        JsonNode nonUuidRaw = notFoundBody(nonUuidPath);
        JsonNode otherTenantRaw = notFoundBody(otherTenantPath);

        assertInstanceIfPresent(otherScopeRaw, otherScopePath);
        assertInstanceIfPresent(unknownUuidRaw, unknownUuidPath);
        assertInstanceIfPresent(nonUuidRaw, nonUuidPath);
        assertInstanceIfPresent(otherTenantRaw, otherTenantPath);

        ObjectNode otherScope = withoutInstance(otherScopeRaw);
        ObjectNode unknownUuid = withoutInstance(unknownUuidRaw);
        ObjectNode nonUuid = withoutInstance(nonUuidRaw);
        ObjectNode otherTenant = withoutInstance(otherTenantRaw);

        assertThat(otherScope).isEqualTo(unknownUuid);
        assertThat(nonUuid).isEqualTo(unknownUuid);
        assertThat(otherTenant).isEqualTo(unknownUuid);
        assertThat(otherScope.get("status").asInt()).isEqualTo(404);
        assertThat(otherScope.get("code").asText()).isEqualTo("MSG04");
        assertThat(otherScope.get("params").isEmpty()).isTrue();
        assertThat(otherScope.has("detail")).isFalse();
        assertThat(otherScope.has("fieldErrors")).isFalse();
        assertThat(otherScopeRaw.toString())
                .doesNotContain("Secret Beta Department Topic")
                .doesNotContain("Secret Beta Tenant Topic");
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-detail-it.test",
            fullName = "KM Detail",
            roles = Role.KNOWLEDGE_MANAGER)
    void returnsNoAskerOrReporterFieldInDetailOrListJson_Edge17_AC_003_11() throws Exception {
        JsonNode closedDetail = okBody(get(PATH + "/" + TOPIC_CLOSED_DEPT_A));
        JsonNode reopenedDetail = okBody(get(PATH + "/" + TOPIC_REOPENED_NO_DEPT));
        JsonNode list = okBody(get(PATH).param("status", "ALL"));

        Set<String> expectedDetailKeys = Set.of(
                "id",
                "title",
                "department",
                "status",
                "reopened",
                "signalCount",
                "signalCountLast30Days",
                "lastSignalAt",
                "assignee",
                "dueDate",
                "overdue",
                "createdAt",
                "examples",
                "closedAt",
                "closedBy",
                "link",
                "reopenedAt",
                "previousLink");
        assertThat(fieldNamesOf(closedDetail)).isEqualTo(expectedDetailKeys);
        assertThat(fieldNamesOf(reopenedDetail)).isEqualTo(expectedDetailKeys);

        Set<String> expectedExampleKeys = Set.of("text", "kind", "occurredAt", "issueKey");
        closedDetail.get("examples").forEach(example -> assertThat(fieldNamesOf(example))
                .isEqualTo(expectedExampleKeys));

        assertNoAskerFieldsAnywhere(closedDetail);
        assertNoAskerFieldsAnywhere(reopenedDetail);
        assertNoAskerFieldsAnywhere(list);
    }

    @Test
    @WithTSolveUser(
            id = ADMIN_USER_STR,
            email = "admin@kg-detail-it.test",
            fullName = "Admin Detail",
            roles = Role.ADMIN)
    void deniesAdminOnlyAccessToDetailWith403Msg08_AC_003_8() throws Exception {
        perform(get(PATH + "/" + TOPIC_CLOSED_DEPT_A))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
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

    private JsonNode okBody(MockHttpServletRequestBuilder request) throws Exception {
        return mapper.readTree(perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    private JsonNode notFoundBody(String path) throws Exception {
        return mapper.readTree(perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    private static void assertExample(JsonNode example, String text, String kind, Instant occurredAt, String issueKey) {
        assertThat(example.get("text").asText()).isEqualTo(text);
        assertThat(example.get("kind").asText()).isEqualTo(kind);
        assertThat(Instant.parse(example.get("occurredAt").asText())).isEqualTo(occurredAt);
        if (issueKey == null) {
            assertThat(example.get("issueKey").isNull()).isTrue();
        } else {
            assertThat(example.get("issueKey").asText()).isEqualTo(issueKey);
        }
    }

    private static void assertInstanceIfPresent(JsonNode problem, String expectedPath) {
        if (problem.has("instance")) {
            assertThat(problem.get("instance").asText()).isEqualTo(expectedPath);
        }
    }

    private static ObjectNode withoutInstance(JsonNode problem) {
        ObjectNode copy = ((ObjectNode) problem).deepCopy();
        copy.remove("instance");
        return copy;
    }

    private static Set<String> fieldNamesOf(JsonNode object) {
        Set<String> names = new LinkedHashSet<>();
        Iterator<String> it = object.fieldNames();
        while (it.hasNext()) {
            names.add(it.next());
        }
        return names;
    }

    private static void assertNoAskerFieldsAnywhere(JsonNode node) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String lower = entry.getKey().toLowerCase();
                assertThat(lower)
                        .as("Unexpected privacy field '%s'", entry.getKey())
                        .doesNotContain("asker")
                        .doesNotContain("reporter")
                        .doesNotContain("author")
                        .doesNotContain("requester")
                        .doesNotContain("userid")
                        .doesNotContain("assignedby")
                        .doesNotContain("sourceref");
                assertNoAskerFieldsAnywhere(entry.getValue());
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                assertNoAskerFieldsAnywhere(item);
            }
        }
    }

    private static void insertSignal(
            JdbcTemplate db,
            UUID id,
            String kind,
            String sourceRef,
            UUID departmentId,
            String text,
            Instant occurredAt,
            UUID topicId) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    knowledge_gap_signal_id, kind, source_ref, department_id, text, vector,
                    occurred_at, received_at, topic_id)
                VALUES (?, ?, ?, ?, ?, CAST(? AS vector), ?, ?, ?)
                """,
                id,
                kind,
                sourceRef,
                departmentId,
                text,
                unitVector(),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
    }

    private static void cleanTenant(JdbcTemplate db, List<UUID> topicIds) {
        db.update("DELETE FROM knowledge_gap_signal WHERE source_ref LIKE 'kgd-%' OR source_ref LIKE 'KGDA-%'");
        for (UUID topicId : topicIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        db.update(
                "DELETE FROM project_membership WHERE project_id IN (?, ?) OR user_id IN (?, ?, ?, ?, ?)",
                PROJECT_A,
                PROJECT_B,
                PM_USER,
                KM_USER,
                RESOLVER_USER,
                CLOSER_EMAIL_ONLY,
                ADMIN_USER);
        db.update("DELETE FROM project WHERE public_id IN (?, ?)", PROJECT_A, PROJECT_B);
        db.update(
                "DELETE FROM user_role WHERE user_id IN (?, ?, ?, ?, ?)",
                PM_USER,
                KM_USER,
                RESOLVER_USER,
                CLOSER_EMAIL_ONLY,
                ADMIN_USER);
        db.update("DELETE FROM app_user WHERE email LIKE ?", "%" + DOMAIN);
        db.update("DELETE FROM department WHERE public_id IN (?, ?)", DEPT_A, DEPT_B);
    }
}
