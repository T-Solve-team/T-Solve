package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupSiteCheckIT {
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");
    private static final String URL = "/api/v1/signups/site-names/{name}";
    private static final String TOKEN_HEADER = "X-Signup-Token";
    private final ObjectMapper json = new ObjectMapper();
    // The limiter is driven by name, so this file compiles before SignupRateLimiter.siteCheck exists.
    private final List<List<Object>> siteChecks = new ArrayList<>();
    private long limitedFor;
    private final SignupRateLimiter limits = mock(SignupRateLimiter.class, call -> {
        if (!call.getMethod().getName().equals("siteCheck")) return Mockito.RETURNS_DEFAULTS.answer(call);
        siteChecks.add(Arrays.asList(call.getArguments()));
        if (limitedFor > 0) throw SignupProblem.limited(limitedFor);
        return null;
    });
    private WebApplicationContextRunner runner;
    private int domains;
    private Instant clockAt = NOW;

    @BeforeEach
    void setup() {
        var outbox = mock(EmailOutboxService.class);
        runner = new WebApplicationContextRunner()
                .withPropertyValues(
                        "tsolve.registry.url=" + PostgresTestBase.emptyDatabase("signup_site_check"),
                        "tsolve.registry.username=" + PostgresTestBase.REGISTRY_USER,
                        "tsolve.registry.password=" + PostgresTestBase.REGISTRY_PASSWORD,
                        "tsolve.registry.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "tsolve.console.signup-token-secret=test-secret",
                        "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.example.test")
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withBean(EmailOutboxService.class, () -> outbox)
                .withBean(MxLookup.class, () -> mock(MxLookup.class))
                .withBean(SignupRateLimiter.class, () -> limits)
                .withBean(Clock.class, () -> Clock.fixed(clockAt, ZoneOffset.UTC))
                .withUserConfiguration(
                        RegistryDataSourceConfig.class,
                        ConsoleConfig.class,
                        SignupCodeConfig.class,
                        SignupController.class);
    }

    private interface Body {
        void run(Fixture f) throws Exception;
    }

    private void withMvc(Body test) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(SignupController.class))
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .build();
            test.run(new Fixture(mvc, context.getBean("registryJdbcClient", JdbcClient.class)));
        });
    }

    private record Fixture(MockMvc mvc, JdbcClient db) {}

    private String token(Fixture f, String state, Instant verifiedUntil) {
        String token = UUID.randomUUID().toString();
        f.db().sql("""
                     insert into signup_email_code
                     (attempt_id,email,code_hash,link_token_hash,verification_token_hash,created_at,expires_at,state,verified_until,mx_not_google)
                     values (?,?,?,?,?,?,?,?,?,false)
                     """)
                .params(
                        UUID.randomUUID(),
                        "alice@company.test",
                        "c",
                        UUID.randomUUID().toString(),
                        SessionTestFixtures.sha256Hex(token),
                        Timestamp.from(NOW.minusSeconds(60)),
                        Timestamp.from(NOW.plusSeconds(3600)),
                        state,
                        Timestamp.from(verifiedUntil))
                .update();
        return token;
    }

    private String valid(Fixture f) {
        return token(f, "VERIFIED", NOW.plusSeconds(600));
    }

    private void workspace(Fixture f, String site) {
        f.db().sql(
                        "insert into tenant_workspace (site_name,company_name,status,db_name,db_user,db_password,schema_version,google_domain) values (?,?,'ACTIVE',?,'u','p','v',?)")
                .params(site, "Co " + site, "db_" + site.replace('-', '_'), "ws" + ++domains + ".test")
                .update();
    }

    private void signup(Fixture f, String site, String status) {
        f.db().sql(
                        "insert into workspace_signup (status,company_name,site_name,google_domain,email,mx_not_google,submitted_at) values (?,?,?,?,?,false,now())")
                .params(status, "Co " + site, site, "su" + ++domains + ".test", "bob" + domains + "@su.test")
                .update();
    }

    private JsonNode check(Fixture f, String token, String name) throws Exception {
        String body = f.mvc()
                .perform(get(URL, name).header(TOKEN_HEADER, token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return json.readTree(body);
    }

    private void answers(Fixture f, String token, String name, boolean available, String code) throws Exception {
        JsonNode body = check(f, token, name);
        assertThat(body.get("available").asBoolean()).as(name).isEqualTo(available);
        assertThat(body.get("code").isNull() ? null : body.get("code").asText())
                .as(name)
                .isEqualTo(code);
        assertThat(body.get("suggestions")).as(name).isEmpty();
    }

    private List<String> suggestions(JsonNode body) {
        var names = new ArrayList<String>();
        body.get("suggestions").forEach(n -> names.add(n.asText()));
        return names;
    }

    @Test
    void checkAnswersFreeBrokenAndReservedNames_AC_002_2_AC_002_3() {
        withMvc(f -> {
            String token = valid(f);
            answers(f, token, "acme-co", true, null);
            answers(f, token, "a".repeat(63), true, null);
            for (String broken : List.of("-acme", "acme-", "acme_co", "a".repeat(64), "ACME", "Acme-Co"))
                answers(f, token, broken, false, "MSG126");
            for (String reserved : List.of("admin", "login", "api", "www", "grafana", "staging"))
                answers(f, token, reserved, false, "MSG139");
        });
    }

    @Test
    void checkAnswersTakenNamesAlikeWithFreeSuggestions_AC_002_3() {
        withMvc(f -> {
            String token = valid(f);
            workspace(f, "acme");
            signup(f, "globex", "PENDING_APPROVAL");
            signup(f, "initech", "PROVISIONING");
            for (String status : List.of("REJECTED", "REPLACED", "APPROVED"))
                signup(f, "gone-" + status.toLowerCase(), status);

            JsonNode workspace = check(f, token, "acme");
            JsonNode openSignup = check(f, token, "globex");
            for (JsonNode body : List.of(workspace, openSignup, check(f, token, "initech"))) {
                assertThat(body.get("available").asBoolean()).isFalse();
                assertThat(body.get("code").asText()).isEqualTo("MSG125");
                assertThat(((ObjectNode) body.deepCopy()).without("suggestions").toString())
                        .isEqualTo("{\"available\":false,\"code\":\"MSG125\"}");
            }
            assertThat(suggestions(workspace)).containsExactly("acme-vn", "acme2026");
            assertThat(suggestions(openSignup)).containsExactly("globex-vn", "globex2026");

            for (String status : List.of("REJECTED", "REPLACED", "APPROVED"))
                answers(f, token, "gone-" + status.toLowerCase(), true, null);

            workspace(f, "acme-vn");
            assertThat(suggestions(check(f, token, "acme"))).containsExactly("acme2026");
        });
    }

    @Test
    void suggestionYearFollowsTheVietnamClock_AC_002_3() {
        clockAt = Instant.parse("2026-12-31T17:30:00Z"); // 2027-01-01 00:30 in Asia/Ho_Chi_Minh
        withMvc(f -> {
            String token = token(f, "VERIFIED", clockAt.plusSeconds(600));
            workspace(f, "acme");
            assertThat(suggestions(check(f, token, "acme"))).containsExactly("acme-vn", "acme2027");
        });
    }

    @Test
    void checkNeedsValidTokenAndCountsPerToken_AC_002_4() {
        withMvc(f -> {
            var mvc = f.mvc();
            mvc.perform(get(URL, "acme-co"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.params.reason").value("VERIFY_AGAIN"));
            for (String refused : List.of(
                    "unknown-token",
                    token(f, "VERIFIED", NOW.minusNanos(1000)),
                    token(f, "VERIFIED", NOW), // boundary: valid only while verified_until > now
                    token(f, "CONSUMED", NOW.plusSeconds(600)))) {
                mvc.perform(get(URL, "acme-co").header(TOKEN_HEADER, refused))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.params.reason").value("VERIFY_AGAIN"));
            }
            assertThat(siteChecks).isEmpty();

            String token = valid(f);
            answers(f, token, "acme-co", true, null);
            assertThat(siteChecks).containsExactly(List.of(SessionTestFixtures.sha256Hex(token)));

            limitedFor = 12;
            mvc.perform(get(URL, "acme-co").header(TOKEN_HEADER, token))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().string("Retry-After", "12"))
                    .andExpect(jsonPath("$.params.retryAfterSeconds").value(12));
        });
    }
}
