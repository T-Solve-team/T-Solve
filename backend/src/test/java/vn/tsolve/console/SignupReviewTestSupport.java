package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.security.SecurityConfig;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleCatalogConfig;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.controller.SignupReviewController;
import vn.tsolve.console.mapper.OperatorAuditMapperImpl;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.console.service.impl.AttemptRecorder;
import vn.tsolve.console.service.impl.ProvisioningTimeoutJob;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.console.service.impl.SignupReviewServiceImpl;
import vn.tsolve.identity.session.OperatorPrincipal;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.service.EmailOutboxService;

@WebMvcTest(controllers = SignupReviewController.class)
@Import({
    SecurityConfig.class,
    GlobalExceptionHandler.class,
    RegistryDataSourceConfig.class,
    ConsoleConfig.class,
    ConsoleCatalogConfig.class,
    SignupCodeConfig.class,
    OperatorAuditMapperImpl.class,
    SignupReviewServiceImpl.class,
    AttemptRecorder.class,
    ProvisioningTimeoutJob.class,
    SignupReviewTestSupport.Fixture.class
})
abstract class SignupReviewTestSupport {
    static final String PATH = "/api/v1/console/signups";
    static final String ACTOR = "operator@tsolve.io.vn";
    static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final String URL = PostgresTestBase.emptyDatabase("signup_review");

    @TestConfiguration
    static class Fixture {
        @Bean
        Clock clock() {
            return new MovableClock();
        }
    }

    /** Stands still at NOW until a test moves it. */
    static final class MovableClock extends Clock {
        private volatile Instant now = NOW;

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }
    }

    @Autowired
    Clock clock;

    void tick(int seconds) {
        ((MovableClock) clock).now = clock.instant().plusSeconds(seconds);
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("REGISTRY_DB_URL", () -> URL);
        registry.add("REGISTRY_DB_USER", () -> PostgresTestBase.REGISTRY_USER);
        registry.add("REGISTRY_DB_PASSWORD", () -> PostgresTestBase.REGISTRY_PASSWORD);
        registry.add("CATALOG_SECRET_KEY", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        registry.add("TSOLVE_SITE_ORIGIN_TEMPLATE", () -> "https://{slug}.example.test");
        registry.add("SIGNUP_TOKEN_SECRET", () -> "test-only-secret");
        registry.add("SIGNUP_PROVISIONING_TIMEOUT_MINUTES", () -> "10");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper mapper;

    @Autowired
    OperatorAuditService audit;

    @Autowired
    WorkspaceCatalog catalog;

    @Autowired
    WorkspaceSignupRepository signups;

    @Autowired
    ProvisioningTimeoutJob job;

    @MockBean
    TenantContext tenants;

    @MockBean
    WorkspaceProvisioning provisioning;

    @MockBean
    EmailOutboxService email;

    @MockBean
    SignupRateLimiter limits;

    JdbcTemplate db;
    UUID id;

    @BeforeEach
    void setup(@Autowired BeanFactory beans) {
        db = new JdbcTemplate(beans.getBean("registryDataSource", DataSource.class));
        ((MovableClock) clock).now = NOW;
        db.execute("TRUNCATE workspace_signup CASCADE");
        db.update("DELETE FROM tenant_workspace");
        id = seed("acme", "PENDING_APPROVAL", 3600);
    }

    UUID seed(String site, String status, int age) {
        return db.queryForObject(
                """
                INSERT INTO workspace_signup (site_name, company_name, google_domain, email, mx_not_google, status, submitted_at)
                VALUES (?, 'Acme', ?, ?, true, ?, ?) RETURNING workspace_signup_id
                """,
                UUID.class,
                site,
                site + ".test",
                "alice@" + site + ".test",
                status,
                Timestamp.from(NOW.minusSeconds(age)));
    }

    WorkspaceSummary workspace(String site, String domain) {
        db.update("""
                INSERT INTO tenant_workspace (site_name, company_name, status, db_name, db_user, db_password, schema_version, google_domain)
                VALUES (?, 'Acme', 'ACTIVE', ?, 'u', 'p', 'v', ?)
                """, site, "db_" + site, domain);
        return catalog.findBySiteName(site).orElseThrow();
    }

    /** A Workspace whose creation reached its first Admin (AC-004.7). */
    WorkspaceSummary workspaceWithFirstAdmin(String site, String domain) {
        var workspace = workspace(site, domain);
        recordFirstAdmin(workspace.id());
        return workspace;
    }

    void recordFirstAdmin(UUID workspaceId) {
        db.update(
                "UPDATE tenant_workspace SET first_admin_account_id=? WHERE workspace_id=?",
                UUID.randomUUID(),
                workspaceId);
    }

    static List<String> errorLines(CapturedOutput output) {
        return output.getOut().lines().filter(line -> line.contains(" ERROR ")).toList();
    }

    void provisioningSince(UUID signup, int seconds) {
        db.update("""
                UPDATE workspace_signup SET status='PROVISIONING', version=1, acted_by=?, acted_at=?
                WHERE workspace_signup_id=?
                """, ACTOR, Timestamp.from(NOW.minusSeconds(seconds)), signup);
    }

    Map<String, Object> row(UUID signup) {
        return db.queryForMap("SELECT * FROM workspace_signup WHERE workspace_signup_id=?", signup);
    }

    void checkAudit(UUID signup, String action, String result, String note) {
        var row = row(signup);
        var entries = audit.list(null, null, null, signup, null, null, 0, 50).getContent();
        assertThat(entries).singleElement().satisfies(entry -> {
            assertThat(entry.action()).isEqualTo(action);
            assertThat(entry.actor()).isEqualTo(row.get("acted_by"));
            assertThat(entry.targetType()).isEqualTo("SIGNUP");
            assertThat(entry.targetId()).isEqualTo(signup);
            assertThat(entry.companyName()).isEqualTo("Acme");
            assertThat(entry.siteName()).isEqualTo(row.get("site_name"));
            assertThat(entry.signupEmailMasked()).isEqualTo("a***@" + row.get("google_domain"));
            assertThat(entry.note()).isEqualTo(note);
            assertThat(entry.result()).isEqualTo(result);
            assertThat(entry.toString()).doesNotContain((String) row.get("email"));
        });
    }

    static RequestPostProcessor operator(String actor) {
        return authentication(
                UsernamePasswordAuthenticationToken.authenticated(new OperatorPrincipal(actor), null, List.of()));
    }

    ResultActions approve(UUID signup, String actor, int version) throws Exception {
        return mvc.perform(post(PATH + "/{id}/approve", signup)
                .with(operator(actor))
                .with(csrf())
                .contentType("application/json")
                .content("{\"version\":" + version + "}"));
    }
}
