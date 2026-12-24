package vn.tsolve.common.session;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.common.session.lookup.WorkspaceStatusLookup;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/** Full application: GET /api/v1/me through the real security chains (review finding 4). */
@SpringBootTest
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
            "DB_PASSWORD=unused"
        })
class SessionMeIT {
    @ServiceConnection
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private static final String REDIS_PASSWORD = UUID.randomUUID().toString();

    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine"))
            .withCommand("redis-server", "--requirepass", REDIS_PASSWORD)
            .withExposedPorts(6379);

    static {
        DB.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("REDIS_HOST", REDIS::getHost);
        registry.add("REDIS_PORT", () -> REDIS.getMappedPort(6379));
        registry.add("REDIS_PASSWORD", () -> REDIS_PASSWORD);
    }

    @Autowired
    private MockMvc mvc;

    // @WithTSolveUser skips the web session filter, so no Workspace is bound to the thread and the real lookup
    // (WorkspaceStatusLookupImpl, KAN-119) would throw. This IT is about the /me shape, not the Workspace state
    // (BUG-242).
    @MockBean
    private WorkspaceStatusLookup workspaceStatus;

    // Same reason: the Workspace's time zone (AC-003.8) needs a bound Workspace.
    @MockBean
    private WorkingHours workingHours;

    @BeforeEach
    void defaultWorkingHours() {
        given(workingHours.current()).willReturn(WorkingHoursSettings.DEFAULT);
    }

    @Test
    void answers401Msg07WithoutASession_AC_003_5() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG07"));
    }

    @Test
    @WithTSolveUser
    void answers200WithTheCurrentUserForAnEmployee_AC_003_1_BUG_242() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").exists())
                .andExpect(jsonPath("$.roles[0]").value(Role.EMPLOYEE.name()))
                .andExpect(jsonPath("$.departments").isArray())
                .andExpect(jsonPath("$.timeZone").value("Asia/Ho_Chi_Minh"));
    }

    @Test
    void documentsA401ResponseOnGetMe_AC_003_6() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.paths['/api/v1/me'].get.responses['401']").exists());
    }

    @Test
    void documentsDepartmentAsNullableInTheServedApiDocs_AC_003_6_edge17() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.CurrentUser.properties.department.nullable")
                        .value(true))
                .andExpect(jsonPath("$.components.schemas.CurrentUser.properties.department.allOf[0].$ref")
                        .value("#/components/schemas/DepartmentRef"));
    }
}
