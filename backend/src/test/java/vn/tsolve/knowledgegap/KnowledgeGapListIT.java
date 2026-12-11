package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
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
class KnowledgeGapListIT {

    private static final String PATH = "/api/v1/knowledge-gaps";
    private static final String DEPARTMENTS_PATH = PATH + "/departments";
    private static final String DOMAIN = "@kg-list-it.test";

    private static final String PM_USER_STR = "55270000-0000-0000-0000-000000000001";
    private static final String KM_USER_STR = "55270000-0000-0000-0000-000000000002";
    private static final String RESOLVER_USER_STR = "55270000-0000-0000-0000-000000000003";
    private static final String IDLE_RESOLVER_STR = "55270000-0000-0000-0000-000000000004";
    private static final String ADMIN_USER_STR = "55270000-0000-0000-0000-000000000005";
    private static final String KM_PM_USER_STR = "55270000-0000-0000-0000-000000000006";

    private static final UUID PM_USER = UUID.fromString(PM_USER_STR);
    private static final UUID KM_USER = UUID.fromString(KM_USER_STR);
    private static final UUID RESOLVER_USER = UUID.fromString(RESOLVER_USER_STR);
    private static final UUID IDLE_RESOLVER = UUID.fromString(IDLE_RESOLVER_STR);
    private static final UUID ADMIN_USER = UUID.fromString(ADMIN_USER_STR);
    private static final UUID KM_PM_USER = UUID.fromString(KM_PM_USER_STR);

    private static final UUID DEPT_A = UUID.fromString("55270000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("55270000-0000-0000-0001-000000000002");
    private static final UUID DEPT_EMPTY_ACTIVE = UUID.fromString("55270000-0000-0000-0001-000000000003");
    private static final UUID DEPT_DEACTIVATED = UUID.fromString("55270000-0000-0000-0001-000000000004");

    private static final UUID PROJECT_A = UUID.fromString("55270000-0000-0000-0002-000000000001");
    private static final UUID PROJECT_B = UUID.fromString("55270000-0000-0000-0002-000000000002");

    // Fixed topic UUIDs so tie-breaking by id ascending is deterministic (TOPIC_TIE_LOW < TOPIC_TIE_HIGH).
    private static final UUID TOPIC_HIGH_RECENT = UUID.fromString("55270000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_TIE_LOW = UUID.fromString("55270000-0000-0000-0003-000000000002");
    private static final UUID TOPIC_TIE_HIGH = UUID.fromString("55270000-0000-0000-0003-000000000003");
    private static final UUID TOPIC_OLDER_LAST = UUID.fromString("55270000-0000-0000-0003-000000000004");
    private static final UUID TOPIC_CLOSED = UUID.fromString("55270000-0000-0000-0003-000000000005");
    private static final UUID TOPIC_NO_DEPT = UUID.fromString("55270000-0000-0000-0003-000000000006");
    private static final UUID TOPIC_FOREIGN = UUID.fromString("55270000-0000-0000-0003-000000000007");
    private static final UUID TOPIC_KM_ASSIGNED = UUID.fromString("55270000-0000-0000-0003-000000000008");
    private static final UUID TOPIC_CLOSED_NO_DEPT = UUID.fromString("55270000-0000-0000-0003-000000000009");
    private static final UUID TOPIC_BETA = UUID.fromString("55270000-0000-0000-0003-000000000099");

    private static final List<UUID> ALL_ACME_TOPICS = List.of(
            TOPIC_HIGH_RECENT,
            TOPIC_TIE_LOW,
            TOPIC_TIE_HIGH,
            TOPIC_OLDER_LAST,
            TOPIC_CLOSED,
            TOPIC_NO_DEPT,
            TOPIC_FOREIGN,
            TOPIC_KM_ASSIGNED,
            TOPIC_CLOSED_NO_DEPT);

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
        Instant now = Instant.now();
        Instant recent1 = now.minus(Duration.ofDays(1));
        Instant recent2 = now.minus(Duration.ofDays(2));
        Instant recent5 = now.minus(Duration.ofDays(5));
        Instant old45 = now.minus(Duration.ofDays(45));

        acme.update("""
                INSERT INTO department(public_id, name, status) VALUES
                    (?, 'KG List Alpha', 'ACTIVE'),
                    (?, 'KG List Beta', 'ACTIVE'),
                    (?, 'KG List Empty', 'ACTIVE'),
                    (?, 'KG List Hidden', 'DEACTIVATED')
                """, DEPT_A, DEPT_B, DEPT_EMPTY_ACTIVE, DEPT_DEACTIVATED);

        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGLA', 'ACTIVE'),
                       (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGLB', 'ACTIVE')
                """, PROJECT_A, DEPT_A, PROJECT_B, DEPT_B);

        acme.update(
                """
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'PM Manager', 'ACTIVE', now()),
                    (?, ?, 'KM Lead', 'ACTIVE', now()),
                    (?, ?, 'Resolver One', 'ACTIVE', now()),
                    (?, ?, NULL, 'ACTIVE', now()),
                    (?, ?, 'Admin Only', 'ACTIVE', now()),
                    (?, ?, 'KM PM Hybrid', 'ACTIVE', now())
                """,
                PM_USER,
                "pm" + DOMAIN,
                KM_USER,
                "km" + DOMAIN,
                RESOLVER_USER,
                "resolver" + DOMAIN,
                IDLE_RESOLVER,
                "idle" + DOMAIN,
                ADMIN_USER,
                "admin" + DOMAIN,
                KM_PM_USER,
                "kmpm" + DOMAIN);

        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now()),
                    (?, 'KNOWLEDGE_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now()),
                    (?, 'TICKET_RESOLVER', now()),
                    (?, 'ADMIN', now()),
                    (?, 'KNOWLEDGE_MANAGER', now()),
                    (?, 'PROJECT_MANAGER', now())
                """, PM_USER, PM_USER, KM_USER, RESOLVER_USER, IDLE_RESOLVER, ADMIN_USER, KM_PM_USER, KM_PM_USER);

        // PM manages PROJECT_A (DEPT_A) and is only a MEMBER of PROJECT_B (DEPT_B).
        acme.update("""
                INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES
                    (?, ?, 'PROJECT_MANAGER'),
                    (?, ?, 'MEMBER'),
                    (?, ?, 'MEMBER'),
                    (?, ?, 'PROJECT_MANAGER')
                """, PM_USER, PROJECT_A, PM_USER, PROJECT_B, RESOLVER_USER, PROJECT_A, KM_PM_USER, PROJECT_A);

        // 1. DEPT_A, OPEN, 3 signals in last 30d + 1 old signal (total 4), assigned to RESOLVER_USER
        insertTopic(
                acme,
                TOPIC_HIGH_RECENT,
                DEPT_A,
                "High recent volume",
                "OPEN",
                4,
                recent1,
                RESOLVER_USER,
                LocalDate.now().plusDays(5),
                recent2);
        insertSignal(acme, "kgl-hr-1", DEPT_A, recent1, TOPIC_HIGH_RECENT);
        insertSignal(acme, "kgl-hr-2", DEPT_A, recent2, TOPIC_HIGH_RECENT);
        insertSignal(acme, "kgl-hr-3", DEPT_A, recent5, TOPIC_HIGH_RECENT);
        insertSignal(acme, "kgl-hr-old", DEPT_A, old45, TOPIC_HIGH_RECENT);
        // Ungrouped signal must never count toward any topic (AC-002.9).
        insertSignal(acme, "kgl-ungrouped", DEPT_A, recent1, null);

        // 2. DEPT_A, OPEN, 1 signal in last 30d, lastSignalAt = recent2, lower UUID (tie-break wins over
        // TOPIC_TIE_HIGH)
        insertTopic(acme, TOPIC_TIE_LOW, DEPT_A, "Tie lower id", "OPEN", 1, recent2, null, null, null);
        insertSignal(acme, "kgl-tl-1", DEPT_A, recent2, TOPIC_TIE_LOW);

        // 3. DEPT_B, OPEN, 1 signal in last 30d, same lastSignalAt = recent2, higher UUID, assigned to PM_USER
        // PM sees this ONLY because it is assigned to PM (not because PM is MEMBER of PROJECT_B).
        insertTopic(acme, TOPIC_TIE_HIGH, DEPT_B, "Assigned to PM in Beta", "OPEN", 1, recent2, PM_USER, null, null);
        insertSignal(acme, "kgl-th-1", DEPT_B, recent2, TOPIC_TIE_HIGH);

        // 4. DEPT_B, OPEN, 1 signal in last 30d, older lastSignalAt = recent5, unassigned (PM must NOT see this)
        insertTopic(
                acme, TOPIC_OLDER_LAST, DEPT_B, "Other department unassigned", "OPEN", 1, recent5, null, null, null);
        insertSignal(acme, "kgl-ol-1", DEPT_B, recent5, TOPIC_OLDER_LAST);

        // 5. DEPT_A, CLOSED, 2 signals in last 30d, assigned to RESOLVER_USER
        insertTopic(acme, TOPIC_CLOSED, DEPT_A, "Closed topic", "CLOSED", 2, recent1, RESOLVER_USER, null, null);
        insertSignal(acme, "kgl-cl-1", DEPT_A, recent1, TOPIC_CLOSED);
        insertSignal(acme, "kgl-cl-2", DEPT_A, recent2, TOPIC_CLOSED);

        // 6. No Department, OPEN, 0 signals in last 30d (only 1 old signal 45d ago), unassigned
        insertTopic(acme, TOPIC_NO_DEPT, null, "No department old signal", "OPEN", 1, old45, null, null, null);
        insertSignal(acme, "kgl-nd-old", null, old45, TOPIC_NO_DEPT);

        // BETA workspace topic must never leak into ACME.
        insertTopic(
                TwoTenantDatabases.tenantB(),
                TOPIC_BETA,
                null,
                "Beta secret gap",
                "OPEN",
                1,
                recent1,
                null,
                null,
                null);
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), ALL_ACME_TOPICS);
        cleanTenant(TwoTenantDatabases.tenantB(), List.of(TOPIC_BETA));
    }

    @Test
    @WithTSolveUser(
            id = PM_USER_STR,
            email = "pm@kg-list-it.test",
            fullName = "PM Manager",
            roles = {Role.PROJECT_MANAGER, Role.TICKET_RESOLVER})
    void scopesListToManagedDepartmentsAndAssignedTopicsForProjectManager_AC_003_2() throws Exception {
        // PM manages DEPT_A (TOPIC_HIGH_RECENT, TOPIC_TIE_LOW) and is assigned TOPIC_TIE_HIGH in DEPT_B.
        // PM does NOT see TOPIC_OLDER_LAST (DEPT_B unassigned), TOPIC_NO_DEPT (No Dept unassigned), or TOPIC_CLOSED
        // (OPEN default).
        JsonNode body = body(get(PATH));

        assertThat(ids(body))
                .containsExactly(TOPIC_HIGH_RECENT.toString(), TOPIC_TIE_LOW.toString(), TOPIC_TIE_HIGH.toString());
        assertThat(body.at("/content/0/signalCount").asInt()).isEqualTo(4);
        assertThat(body.at("/content/0/signalCountLast30Days").asInt()).isEqualTo(3);
        assertThat(body.at("/content/0/reopened").asBoolean()).isTrue();
        assertThat(body.at("/content/0/assignee/name").asText()).isEqualTo("Resolver One");
        assertThat(body.at("/content/0/department/name").asText()).isEqualTo("KG List Alpha");
        assertThat(body.toString()).doesNotContain("Beta secret gap");

        // assignedToMe=true narrows to topics assigned to PM.
        JsonNode mine = body(get(PATH).param("assignedToMe", "true"));
        assertThat(ids(mine)).containsExactly(TOPIC_TIE_HIGH.toString());

        // status=CLOSED shows PM's managed closed topic.
        JsonNode closed = body(get(PATH).param("status", "CLOSED"));
        assertThat(ids(closed)).containsExactly(TOPIC_CLOSED.toString());
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-list-it.test",
            fullName = "KM Lead",
            roles = Role.KNOWLEDGE_MANAGER)
    void scopesAllTopicsIncludingNoDepartmentOrdersByRecentThenLastSignalThenIdAndPages_AC_003_2_AC_003_4()
            throws Exception {
        // KM sees every OPEN topic in ACME, ordered by:
        // 1. TOPIC_HIGH_RECENT (3 recent)
        // 2. TOPIC_TIE_LOW (1 recent, recent2, lower id)
        // 3. TOPIC_TIE_HIGH (1 recent, recent2, higher id)
        // 4. TOPIC_OLDER_LAST (1 recent, recent5)
        // 5. TOPIC_NO_DEPT (0 recent, old45)
        JsonNode allOpen = body(get(PATH));
        assertThat(ids(allOpen))
                .containsExactly(
                        TOPIC_HIGH_RECENT.toString(),
                        TOPIC_TIE_LOW.toString(),
                        TOPIC_TIE_HIGH.toString(),
                        TOPIC_OLDER_LAST.toString(),
                        TOPIC_NO_DEPT.toString());
        assertThat(allOpen.at("/content/4/department").isNull()).isTrue();
        assertThat(allOpen.at("/content/4/signalCount").asInt()).isEqualTo(1);
        assertThat(allOpen.at("/content/4/signalCountLast30Days").asInt()).isZero();
        assertThat(allOpen.toString()).doesNotContain("Beta secret gap");

        // Paging: page 0 size 2, page 1 size 2, page 2 size 2, past end page 10.
        JsonNode page0 = body(get(PATH).param("page", "0").param("size", "2"));
        assertThat(ids(page0)).containsExactly(TOPIC_HIGH_RECENT.toString(), TOPIC_TIE_LOW.toString());
        assertThat(page0.at("/page/totalElements").asInt()).isEqualTo(5);
        assertThat(page0.at("/page/totalPages").asInt()).isEqualTo(3);

        JsonNode page1 = body(get(PATH).param("page", "1").param("size", "2"));
        assertThat(ids(page1)).containsExactly(TOPIC_TIE_HIGH.toString(), TOPIC_OLDER_LAST.toString());

        JsonNode page2 = body(get(PATH).param("page", "2").param("size", "2"));
        assertThat(ids(page2)).containsExactly(TOPIC_NO_DEPT.toString());

        JsonNode pastEnd = body(get(PATH).param("page", "10").param("size", "2"));
        assertThat(ids(pastEnd)).isEmpty();
        assertThat(pastEnd.at("/page/totalElements").asInt()).isEqualTo(5);

        // size > 100 is capped to 100.
        JsonNode capped = body(get(PATH).param("size", "500"));
        assertThat(capped.at("/page/size").asInt()).isEqualTo(100);

        // departmentId=none selects only No Department topics (AC-003.3).
        JsonNode noDept = body(get(PATH).param("departmentId", "none"));
        assertThat(ids(noDept)).containsExactly(TOPIC_NO_DEPT.toString());

        // status=ALL includes closed topic ordered by its 2 recent signals.
        JsonNode allStatuses = body(get(PATH).param("status", "ALL"));
        assertThat(ids(allStatuses))
                .containsExactly(
                        TOPIC_HIGH_RECENT.toString(),
                        TOPIC_CLOSED.toString(),
                        TOPIC_TIE_LOW.toString(),
                        TOPIC_TIE_HIGH.toString(),
                        TOPIC_OLDER_LAST.toString(),
                        TOPIC_NO_DEPT.toString());
    }

    @Test
    @WithTSolveUser(
            id = RESOLVER_USER_STR,
            email = "resolver@kg-list-it.test",
            fullName = "Resolver One",
            roles = Role.TICKET_RESOLVER)
    void scopesListToAssignedTopicsOnlyForResolver_AC_003_2() throws Exception {
        assertThat(ids(body(get(PATH)))).containsExactly(TOPIC_HIGH_RECENT.toString());
        assertThat(ids(body(get(PATH).param("status", "ALL"))))
                .containsExactly(TOPIC_HIGH_RECENT.toString(), TOPIC_CLOSED.toString());
    }

    @Test
    @WithTSolveUser(
            id = IDLE_RESOLVER_STR,
            email = "idle@kg-list-it.test",
            fullName = "Idle Resolver",
            roles = Role.TICKET_RESOLVER)
    void returnsEmptyPageAndDepartmentsForResolverWithNoAssignedTopics_AC_003_2_AC_003_7() throws Exception {
        JsonNode list = body(get(PATH).param("status", "ALL"));
        assertThat(ids(list)).isEmpty();
        assertThat(list.at("/page/totalElements").asInt()).isZero();

        JsonNode departments = body(get(DEPARTMENTS_PATH));
        assertThat(departments.isArray()).isTrue();
        assertThat(departments).isEmpty();
    }

    @Test
    @WithTSolveUser(id = ADMIN_USER_STR, email = "admin@kg-list-it.test", fullName = "Admin Only", roles = Role.ADMIN)
    void deniesAdminOnlyAccessWith403Msg08_AC_003_2_AC_003_8() throws Exception {
        perform(get(PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        perform(get(DEPARTMENTS_PATH))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-list-it.test",
            fullName = "KM Lead",
            roles = Role.KNOWLEDGE_MANAGER)
    void returnsActiveDepartmentsAndNoDepartmentForKnowledgeManager_AC_003_7() throws Exception {
        JsonNode departments = body(get(DEPARTMENTS_PATH));
        List<String> fixtureNames = new ArrayList<>();
        departments.forEach(node -> {
            String name = node.get("name").asText();
            if (name.startsWith("KG List ") || "No Department".equals(name)) {
                fixtureNames.add(name);
            }
        });
        assertThat(fixtureNames).containsExactly("KG List Alpha", "KG List Beta", "KG List Empty", "No Department");
        JsonNode last = departments.get(departments.size() - 1);
        assertThat(last.get("id").isNull()).isTrue();
        assertThat(last.get("name").asText()).isEqualTo("No Department");
    }

    @Test
    @WithTSolveUser(
            id = PM_USER_STR,
            email = "pm@kg-list-it.test",
            fullName = "PM Manager",
            roles = {Role.PROJECT_MANAGER, Role.TICKET_RESOLVER})
    void returnsManagedAndAssignedDepartmentsWithoutNoDepartmentForProjectManager_AC_003_7() throws Exception {
        JsonNode departments = body(get(DEPARTMENTS_PATH));
        List<String> names = new ArrayList<>();
        departments.forEach(node -> names.add(node.get("name").asText()));
        assertThat(names).containsExactly("KG List Alpha", "KG List Beta");
    }

    @Test
    @WithTSolveUser(
            id = PM_USER_STR,
            email = "pm@kg-list-it.test",
            fullName = "PM Manager",
            roles = {Role.PROJECT_MANAGER, Role.TICKET_RESOLVER})
    void filtersByManagedAndForeignDepartmentWithinScopeForProjectManager_AC_003_2_AC_003_3() throws Exception {
        Instant recent = Instant.now().minus(Duration.ofDays(1));
        insertTopic(
                TwoTenantDatabases.tenantA(),
                TOPIC_FOREIGN,
                DEPT_EMPTY_ACTIVE,
                "Foreign department topic",
                "OPEN",
                1,
                recent,
                null,
                null,
                null);
        insertSignal(TwoTenantDatabases.tenantA(), "kgl-for-1", DEPT_EMPTY_ACTIVE, recent, TOPIC_FOREIGN);

        // Managed department: only its OPEN gaps, not PM's assigned gap in DEPT_B.
        JsonNode managed = body(get(PATH).param("departmentId", DEPT_A.toString()));
        assertThat(ids(managed)).containsExactly(TOPIC_HIGH_RECENT.toString(), TOPIC_TIE_LOW.toString());

        // Non-managed department with an assigned gap: only the assigned gap, not the unassigned gap in DEPT_B.
        JsonNode assignedInOther = body(get(PATH).param("departmentId", DEPT_B.toString()));
        assertThat(ids(assignedInOther)).containsExactly(TOPIC_TIE_HIGH.toString());

        // Foreign department with an OPEN unassigned gap: empty page (200), no scope leak.
        JsonNode foreign = body(get(PATH).param("departmentId", DEPT_EMPTY_ACTIVE.toString()));
        assertThat(ids(foreign)).isEmpty();
        assertThat(foreign.at("/page/totalElements").asInt()).isZero();
    }

    @Test
    @WithTSolveUser(
            id = RESOLVER_USER_STR,
            email = "resolver@kg-list-it.test",
            fullName = "Resolver One",
            roles = Role.TICKET_RESOLVER)
    void returnsEmptyPageWhenResolverFiltersForeignDepartment_AC_003_2_AC_003_3() throws Exception {
        // DEPT_B has OPEN gaps, none assigned to RESOLVER_USER.
        JsonNode foreign = body(get(PATH).param("departmentId", DEPT_B.toString()));
        assertThat(ids(foreign)).isEmpty();
        assertThat(foreign.at("/page/totalElements").asInt()).isZero();

        // DEPT_A has an assigned gap and an unassigned gap: resolver sees only the assigned gap.
        JsonNode ownDepartment = body(get(PATH).param("departmentId", DEPT_A.toString()));
        assertThat(ids(ownDepartment)).containsExactly(TOPIC_HIGH_RECENT.toString());
    }

    @Test
    @WithTSolveUser(
            id = KM_PM_USER_STR,
            email = "kmpm@kg-list-it.test",
            fullName = "KM PM Hybrid",
            roles = {Role.KNOWLEDGE_MANAGER, Role.PROJECT_MANAGER})
    void grantsFullScopeToUserWithKnowledgeManagerAndProjectManagerRoles_AC_003_2_AC_003_7() throws Exception {
        // User manages only DEPT_A as PM, but KM role grants full Workspace visibility.
        JsonNode allOpen = body(get(PATH));
        assertThat(ids(allOpen))
                .containsExactly(
                        TOPIC_HIGH_RECENT.toString(),
                        TOPIC_TIE_LOW.toString(),
                        TOPIC_TIE_HIGH.toString(),
                        TOPIC_OLDER_LAST.toString(),
                        TOPIC_NO_DEPT.toString());

        JsonNode betaOnly = body(get(PATH).param("departmentId", DEPT_B.toString()));
        assertThat(ids(betaOnly)).containsExactly(TOPIC_TIE_HIGH.toString(), TOPIC_OLDER_LAST.toString());

        JsonNode departments = body(get(DEPARTMENTS_PATH));
        List<String> fixtureNames = new ArrayList<>();
        departments.forEach(node -> {
            String name = node.get("name").asText();
            if (name.startsWith("KG List ") || "No Department".equals(name)) {
                fixtureNames.add(name);
            }
        });
        assertThat(fixtureNames).containsExactly("KG List Alpha", "KG List Beta", "KG List Empty", "No Department");
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-list-it.test",
            fullName = "KM Lead",
            roles = Role.KNOWLEDGE_MANAGER)
    void narrowsKnowledgeManagerListToAssignedTopicsWhenAssignedToMeTrue_AC_003_3() throws Exception {
        // With no topics assigned to KM, assignedToMe=true yields an empty page (not all topics).
        JsonNode noneAssigned = body(get(PATH).param("assignedToMe", "true"));
        assertThat(ids(noneAssigned)).isEmpty();
        assertThat(noneAssigned.at("/page/totalElements").asInt()).isZero();

        Instant recent = Instant.now().minus(Duration.ofDays(1));
        insertTopic(
                TwoTenantDatabases.tenantA(),
                TOPIC_KM_ASSIGNED,
                DEPT_B,
                "Assigned to KM",
                "OPEN",
                1,
                recent,
                KM_USER,
                null,
                null);
        insertSignal(TwoTenantDatabases.tenantA(), "kgl-km-1", DEPT_B, recent, TOPIC_KM_ASSIGNED);

        JsonNode ownOnly = body(get(PATH).param("assignedToMe", "true"));
        assertThat(ids(ownOnly)).containsExactly(TOPIC_KM_ASSIGNED.toString());
        assertThat(ownOnly.at("/page/totalElements").asInt()).isEqualTo(1);
    }

    @Test
    @WithTSolveUser(
            id = KM_USER_STR,
            email = "km@kg-list-it.test",
            fullName = "KM Lead",
            roles = Role.KNOWLEDGE_MANAGER)
    void combinesClosedStatusAndNoDepartmentFilterWithAnd_AC_003_3() throws Exception {
        // Seed has TOPIC_CLOSED (DEPT_A) and TOPIC_NO_DEPT (OPEN), so CLOSED + none is empty.
        JsonNode noneMatching = body(get(PATH).param("status", "CLOSED").param("departmentId", "none"));
        assertThat(ids(noneMatching)).isEmpty();
        assertThat(noneMatching.at("/page/totalElements").asInt()).isZero();

        Instant recent = Instant.now().minus(Duration.ofDays(1));
        insertTopic(
                TwoTenantDatabases.tenantA(),
                TOPIC_CLOSED_NO_DEPT,
                null,
                "Closed without department",
                "CLOSED",
                1,
                recent,
                null,
                null,
                null);
        insertSignal(TwoTenantDatabases.tenantA(), "kgl-cnd-1", null, recent, TOPIC_CLOSED_NO_DEPT);

        JsonNode matched = body(get(PATH).param("status", "CLOSED").param("departmentId", "none"));
        assertThat(ids(matched)).containsExactly(TOPIC_CLOSED_NO_DEPT.toString());
        assertThat(matched.at("/page/totalElements").asInt()).isEqualTo(1);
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

    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        return mapper.readTree(perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
    }

    private static List<String> ids(JsonNode body) {
        List<String> result = new ArrayList<>();
        body.get("content").forEach(row -> result.add(row.get("id").asText()));
        return result;
    }

    private static void insertTopic(
            JdbcTemplate db,
            UUID id,
            UUID departmentId,
            String title,
            String status,
            int signalCount,
            Instant lastSignalAt,
            UUID assigneeId,
            LocalDate dueDate,
            Instant reopenedAt) {
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, reopened_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                departmentId,
                title,
                unitVector(),
                status,
                signalCount,
                Timestamp.from(lastSignalAt),
                assigneeId,
                dueDate == null ? null : Date.valueOf(dueDate),
                reopenedAt == null ? null : Timestamp.from(reopenedAt),
                Timestamp.from(lastSignalAt));
    }

    private static void insertSignal(
            JdbcTemplate db, String sourceRef, UUID departmentId, Instant occurredAt, UUID topicId) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at, topic_id)
                VALUES ('CHATBOT_WEB', ?, ?, 'Sample signal text', CAST(? AS vector), ?, ?, ?)
                """,
                sourceRef,
                departmentId,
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
        db.update("DELETE FROM knowledge_gap_signal WHERE source_ref LIKE 'kgl-%'");
        for (UUID topicId : topicIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        db.update(
                "DELETE FROM project_membership WHERE project_id IN (?, ?) OR user_id IN (?, ?, ?, ?, ?, ?)",
                PROJECT_A,
                PROJECT_B,
                PM_USER,
                KM_USER,
                RESOLVER_USER,
                IDLE_RESOLVER,
                ADMIN_USER,
                KM_PM_USER);
        db.update("DELETE FROM project WHERE public_id IN (?, ?)", PROJECT_A, PROJECT_B);
        db.update(
                "DELETE FROM user_role WHERE user_id IN (?, ?, ?, ?, ?, ?)",
                PM_USER,
                KM_USER,
                RESOLVER_USER,
                IDLE_RESOLVER,
                ADMIN_USER,
                KM_PM_USER);
        db.update("DELETE FROM app_user WHERE email LIKE ?", "%" + DOMAIN);
        db.update(
                "DELETE FROM department WHERE public_id IN (?, ?, ?, ?)",
                DEPT_A,
                DEPT_B,
                DEPT_EMPTY_ACTIVE,
                DEPT_DEACTIVATED);
    }
}
