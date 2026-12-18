package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.dto.ReplaceJiraMappingRequest;
import vn.tsolve.identity.service.JiraDirectoryReader;
import vn.tsolve.identity.service.JiraMappingService;
import vn.tsolve.identity.signin.port.TenantScope;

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
@WithTSolveUser(roles = Role.ADMIN)
class JiraMappingIT {
    private static final String PATH = "/api/v1/identity/jira-mapping";
    private static final String EMPTY = """
            {"projectRoles":[],"groups":[],"categories":[]}
            """;
    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JiraMappingService service;

    @MockBean
    private JiraDirectoryReader directory;

    private final UUID acmeDepartment = UUID.randomUUID();
    private final UUID betaDepartment = UUID.randomUUID();
    private final List<UUID> seededDepartments = new ArrayList<>();

    @BeforeEach
    void seed() {
        seedDepartment(TwoTenantDatabases.tenantA(), acmeDepartment);
        seedDepartment(TwoTenantDatabases.tenantB(), betaDepartment);
    }

    @AfterEach
    void cleanUp() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM jira_role_mapping");
            db.update("DELETE FROM jira_group_mapping");
            db.update("DELETE FROM jira_category_mapping");
            for (UUID id : seededDepartments) {
                db.update("DELETE FROM department WHERE public_id = ?", id);
            }
        }
    }

    @Test
    void includesOnlyActiveDepartmentOptions_AC_012_2() throws Exception {
        UUID inactiveDepartment = UUID.randomUUID();
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        seedDepartment(db, inactiveDepartment);
        db.update("UPDATE department SET status = 'DEACTIVATED' WHERE public_id = ?", inactiveDepartment);
        when(directory.readOptions()).thenAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            assertThat(scope.currentWorkspaceId()).isEqualTo(ACME);
            return new JiraDirectoryReader.Options(List.of(), List.of(), List.of());
        });

        perform(ACME, get(PATH + "/options"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectRoles").isEmpty())
                .andExpect(jsonPath("$.groups").isEmpty())
                .andExpect(jsonPath("$.categories").isEmpty())
                .andExpect(jsonPath("$.departments[*].departmentId", hasItem(acmeDepartment.toString())))
                .andExpect(jsonPath("$.departments[*].departmentId", not(hasItem(inactiveDepartment.toString()))));
    }

    @Test
    void readsSortedBoundMapping_AC_012_1_BUG_429() throws Exception {
        JsonNode tenantB = putMapping(BETA, mapping(betaDepartment, "beta"));
        perform(ACME, get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups").isEmpty());
        putMapping(ACME, mapping(acmeDepartment, "acme"));

        perform(ACME, get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectRoles[*].jiraRoleName", contains("alpha acme", "Zulu acme")))
                .andExpect(jsonPath("$.groups[*].jiraGroupName", contains("alpha acme", "Zulu acme")))
                .andExpect(jsonPath("$.categories[*].jiraCategoryName", contains("alpha acme", "Zulu acme")))
                .andExpect(jsonPath("$.categories[0].department.departmentId").value(acmeDepartment.toString()))
                .andExpect(jsonPath("$.categories[0].department.name").value("Mapping fixture " + acmeDepartment));
        assertThat(readMapping(BETA)).isEqualTo(tenantB);
    }

    @Test
    void replacesAllListsAtomically_AC_012_4_BUG_430() throws Exception {
        putMapping(ACME, mapping(acmeDepartment, "original"));
        JsonNode tenantB = putMapping(BETA, mapping(betaDepartment, "beta"));
        ObjectNode replacement = mapper.createObjectNode();
        JsonNode rows = mapper.readTree(mapping(acmeDepartment, "replacement"));
        for (String list : List.of("projectRoles", "groups", "categories")) {
            replacement.putArray(list).add(rows.get(list).get(0));
        }
        JsonNode saved = putMapping(ACME, replacement.toString());
        assertThat(saved).isEqualTo(readMapping(ACME));
        assertThat(saved.path("projectRoles").size()).isEqualTo(1);
        assertThat(saved.path("groups").size()).isEqualTo(1);
        assertThat(saved.path("categories").size()).isEqualTo(1);
        assertThat(saved.path("categories").get(0).path("jiraCategoryName").asText())
                .isEqualTo("Zulu replacement");
        long audits = auditCount();
        // Exercise rollback at the transaction boundary with a deliberately invalid audit actor.
        var request = ReplaceJiraMappingRequest.parse(mapping(acmeDepartment, "rolled back"), mapper);
        var actor = new TSolveUser(UUID.randomUUID(), "a".repeat(255) + "@example.test", "Admin", Set.of(Role.ADMIN));
        var originalContext = SecurityContextHolder.getContext();
        var failingContext = SecurityContextHolder.createEmptyContext();
        failingContext.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(actor, null, actor.authorities()));
        SecurityContextHolder.setContext(failingContext);
        try {
            assertThatThrownBy(() -> scope.runIn(ACME, () -> service.replaceMapping(request)))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            SecurityContextHolder.setContext(originalContext);
        }
        assertThat(readMapping(ACME)).isEqualTo(saved);
        assertThat(auditCount()).isEqualTo(audits);

        assertThat(putMapping(ACME, EMPTY)).isEqualTo(mapper.readTree(EMPTY));
        assertThat(readMapping(BETA)).isEqualTo(tenantB);
    }

    @Test
    void rejectsInvalidShapeDuplicatesRolesOrDepartments_AC_012_5_BUG_430() throws Exception {
        JsonNode original = putMapping(ACME, mapping(acmeDepartment, "original"));
        long audits = auditCount();
        for (String invalid : List.of(
                "",
                "[]",
                "{",
                "{}",
                EMPTY + "{}",
                EMPTY.replace("[]", "null"),
                mapping(acmeDepartment, "invalid").replace("\"RESOLVER\"", "\"MEMBER\""),
                mapping(betaDepartment, "invalid"),
                mapping(UUID.randomUUID(), "invalid"))) {
            assertRejected(invalid);
        }
        for (String list : List.of("projectRoles", "groups", "categories")) {
            ObjectNode duplicate = (ObjectNode) mapper.readTree(mapping(acmeDepartment, "duplicate"));
            duplicate.withArray(list).add(duplicate.get(list).get(0));
            assertRejected(duplicate.toString());
        }
        UUID inactiveDepartment = UUID.randomUUID();
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        seedDepartment(db, inactiveDepartment);
        db.update("UPDATE department SET status = 'DEACTIVATED' WHERE public_id = ?", inactiveDepartment);
        assertRejected(mapping(inactiveDepartment, "inactive"));
        assertThat(readMapping(ACME)).isEqualTo(original);
        assertThat(auditCount()).isEqualTo(audits);
    }

    @Test
    void auditsChangedMappingOnly_AC_012_7() throws Exception {
        JsonNode before = putMapping(ACME, mapping(acmeDepartment, "before"));
        long audits = auditCount();

        JsonNode after = putMapping(ACME, mapping(acmeDepartment, "after"));
        assertThat(after).isNotEqualTo(before);
        ObjectNode reordered = mapper.createObjectNode();
        for (String list : List.of("projectRoles", "groups", "categories")) {
            reordered
                    .putArray(list)
                    .add(after.get(list).get(1))
                    .add(after.get(list).get(0));
        }
        assertThat(putMapping(ACME, reordered.toString())).isEqualTo(after);
        assertThat(auditCount()).isEqualTo(audits + 1);
        String details = TwoTenantDatabases.tenantA().queryForObject("""
                SELECT details::text FROM audit_log_entry
                WHERE action = 'ROLE_CHANGE' AND target_type = 'JIRA_MAPPING' AND target_id = ?
                ORDER BY created_at DESC LIMIT 1
                """, String.class, ACME);
        JsonNode event = mapper.readTree(details);
        assertThat(event.path("before")).isEqualTo(before);
        assertThat(event.path("after")).isEqualTo(after);
    }

    @Test
    void ignoresInactiveDepartmentInEffectiveMapping_AC_012_8() throws Exception {
        UUID otherDepartment = UUID.randomUUID();
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        seedDepartment(db, otherDepartment);
        ObjectNode mixed = (ObjectNode) mapper.readTree(mapping(acmeDepartment, "acme"));
        JsonNode otherRows = mapper.readTree(mapping(otherDepartment, "acme"));
        mixed.withArray("groups").set(0, otherRows.get("groups").get(0));
        mixed.withArray("categories").set(0, otherRows.get("categories").get(0));
        JsonNode saved = putMapping(ACME, mixed.toString());
        assertThat(scope.runIn(ACME, service::getEffectiveMapping).groups()).hasSize(2);
        db.update("UPDATE department SET status = 'DEACTIVATED' WHERE public_id = ?", acmeDepartment);

        var effective = scope.runIn(ACME, service::getEffectiveMapping);
        assertThat(effective.projectRoles()).hasSize(2);
        assertThat(effective.groups())
                .singleElement()
                .satisfies(row -> assertThat(row.department().departmentId()).isEqualTo(otherDepartment));
        assertThat(effective.categories())
                .singleElement()
                .satisfies(row -> assertThat(row.department().departmentId()).isEqualTo(otherDepartment));
        assertThat(readMapping(ACME)).isEqualTo(saved);
    }

    private void assertRejected(String body) throws Exception {
        perform(ACME, putRequest(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.params.field_name").value("Jira mapping"))
                .andExpect(result ->
                        assertThat(result.getResolvedException()).isInstanceOf(FieldMessageCodeException.class));
    }

    private long auditCount() {
        return TwoTenantDatabases.tenantA().queryForObject("""
                SELECT count(*) FROM audit_log_entry
                WHERE action = 'ROLE_CHANGE' AND target_type = 'JIRA_MAPPING' AND target_id = ?
                """, Long.class, ACME);
    }

    private JsonNode putMapping(UUID workspace, String body) throws Exception {
        return response(perform(workspace, putRequest(body)));
    }

    private JsonNode readMapping(UUID workspace) throws Exception {
        return response(perform(workspace, get(PATH)));
    }

    private JsonNode response(ResultActions result) throws Exception {
        return mapper.readTree(
                result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private RequestBuilder putRequest(String body) {
        return put(PATH).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions perform(UUID workspace, RequestBuilder request) {
        return scope.runIn(workspace, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception failure) {
                throw new AssertionError(failure);
            }
        });
    }

    private void seedDepartment(JdbcTemplate db, UUID id) {
        seededDepartments.add(id);
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, ?, 'ACTIVE')", id, "Mapping fixture " + id);
    }

    private String mapping(UUID department, String suffix) {
        return """
                {"projectRoles":[
                   {"jiraRoleId":"2","jiraRoleName":"Zulu %2$s","projectRole":"RESOLVER"},
                   {"jiraRoleId":"1","jiraRoleName":"alpha %2$s","projectRole":"PROJECT_MANAGER"}],
                 "groups":[
                   {"jiraGroupId":"2","jiraGroupName":"Zulu %2$s","department":{"departmentId":"%1$s","name":"Mapping fixture %1$s"}},
                   {"jiraGroupId":"1","jiraGroupName":"alpha %2$s","department":{"departmentId":"%1$s","name":"Mapping fixture %1$s"}}],
                 "categories":[
                   {"jiraCategoryId":"2","jiraCategoryName":"Zulu %2$s","department":{"departmentId":"%1$s","name":"Mapping fixture %1$s"}},
                   {"jiraCategoryId":"1","jiraCategoryName":"alpha %2$s","department":{"departmentId":"%1$s","name":"Mapping fixture %1$s"}}]}
                """.formatted(department, suffix);
    }
}
