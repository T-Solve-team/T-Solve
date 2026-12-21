package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.exception.GlobalExceptionHandler;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupSubmitIT {
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");
    private static final String URL = "/api/v1/signups";
    private static final String TOKEN_HEADER = "X-Signup-Token";
    private static final String OPEN = "status in ('PENDING_APPROVAL','PROVISIONING')";
    private final ObjectMapper json = new ObjectMapper();
    private final List<OutboundEmail> sent = Collections.synchronizedList(new ArrayList<>());
    private WebApplicationContextRunner runner;
    private int seeded;

    @BeforeEach
    void setup() {
        var outbox = mock(EmailOutboxService.class);
        when(outbox.queuePlatform(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            sent.add(call.getArgument(0));
            return UUID.randomUUID();
        });
        runner = new WebApplicationContextRunner()
                .withPropertyValues(
                        "tsolve.registry.url=" + PostgresTestBase.emptyDatabase("signup_submit"),
                        "tsolve.registry.username=" + PostgresTestBase.REGISTRY_USER,
                        "tsolve.registry.password=" + PostgresTestBase.REGISTRY_PASSWORD,
                        "tsolve.registry.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "tsolve.console.signup-token-secret=test-secret",
                        "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.example.test")
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withBean(EmailOutboxService.class, () -> outbox)
                .withBean(MxLookup.class, () -> mock(MxLookup.class))
                .withBean(SignupRateLimiter.class, () -> mock(SignupRateLimiter.class))
                .withBean(Clock.class, () -> Clock.fixed(NOW, ZoneOffset.UTC))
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

    private String token(Fixture f, String email, String state, Instant verifiedUntil, boolean mxNotGoogle) {
        String token = UUID.randomUUID().toString();
        f.db().sql("""
                     insert into signup_email_code
                     (attempt_id,email,code_hash,link_token_hash,verification_token_hash,created_at,expires_at,state,verified_until,mx_not_google)
                     values (?,?,?,?,?,?,?,?,?,?)
                     """)
                .params(
                        UUID.randomUUID(),
                        email,
                        "c",
                        UUID.randomUUID().toString(),
                        SessionTestFixtures.sha256Hex(token),
                        Timestamp.from(NOW.minusSeconds(60)),
                        Timestamp.from(NOW.plusSeconds(3600)),
                        state,
                        Timestamp.from(verifiedUntil),
                        mxNotGoogle)
                .update();
        return token;
    }

    private String valid(Fixture f, String email) {
        return token(f, email, "VERIFIED", NOW.plusSeconds(600), false);
    }

    private void workspace(Fixture f, String site, String domain) {
        f.db().sql(
                        "insert into tenant_workspace (site_name,company_name,status,db_name,db_user,db_password,schema_version,google_domain) values (?,?,'ACTIVE',?,'u','p','v',?)")
                .params(site, "Co " + site, "db_" + site.replace('-', '_'), domain)
                .update();
    }

    private void signup(Fixture f, String site, String domain, String email, String status) {
        signup(f, "Co " + site, site, domain, email, status);
    }

    private void signup(Fixture f, String company, String site, String domain, String email, String status) {
        seeded++;
        f.db().sql(
                        "insert into workspace_signup (status,company_name,site_name,google_domain,email,mx_not_google,submitted_at) values (?,?,?,?,?,false,now())")
                .params(status, company, site, domain, email)
                .update();
    }

    private ResultActions submit(Fixture f, String token, ObjectNode body) throws Exception {
        var request = post(URL).contentType(MediaType.APPLICATION_JSON).content(body.toString());
        return f.mvc().perform(token == null ? request : request.header(TOKEN_HEADER, token));
    }

    private ObjectNode body(String company, String site) {
        return json.createObjectNode().put("companyName", company).put("siteName", site);
    }

    private ObjectNode body(String site) {
        return body("Acme", site);
    }

    private String refused(ResultActions result, int status, String field, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.fieldErrors[0].code").value(code))
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String stateOf(Fixture f, String token) {
        return f.db().sql("select state from signup_email_code where verification_token_hash=?")
                .param(SessionTestFixtures.sha256Hex(token))
                .query(String.class)
                .single();
    }

    private int count(Fixture f, String where) {
        return f.db().sql("select count(*) from workspace_signup where " + where)
                .query(Integer.class)
                .single();
    }

    /** A refusal stores nothing, queues nothing and leaves the token alive. */
    private void untouched(Fixture f, String token) {
        assertThat(count(f, "true")).isEqualTo(seeded);
        assertThat(sent).isEmpty();
        assertThat(stateOf(f, token)).isEqualTo("VERIFIED");
    }

    private String siteAnswerCode(Fixture f, String token, String name) throws Exception {
        String answer = f.mvc()
                .perform(get(URL + "/site-names/{name}", name).header(TOKEN_HEADER, token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode code = json.readTree(answer).get("code");
        return code.isNull() ? null : code.asText();
    }

    @Test
    void submitChecksCompanyNameInCodePoints_AC_002_5() {
        withMvc(f -> {
            String token = valid(f, "alice@company.test");
            for (String blank : new String[] {null, "", "   "})
                refused(submit(f, token, body(blank, "acme")), 400, "companyName", "MSG01");
            ObjectNode tooLong = body("\u1EC7".repeat(201), "acme");
            submit(f, token, tooLong)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("companyName"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.reason").value("COMPANY_NAME_TOO_LONG"));
            untouched(f, token);

            // 200 code points, 201 UTF-16 units, wrapped in ASCII spaces.
            String name = "\u1EC7".repeat(199) + "\uD83D\uDE00";
            submit(f, token, body("  " + name + "  ", "acme")).andExpect(status().isCreated());
            assertThat(f.db().sql("select company_name from workspace_signup")
                            .query(String.class)
                            .single())
                    .isEqualTo(name);

            // C8: a company name another open Sign-up already uses is allowed.
            signup(f, "Acme", "bob-site", "bob.test", "bob@bob.test", "PENDING_APPROVAL");
            submit(f, valid(f, "carol@carol.test"), body("Acme", "carol-site")).andExpect(status().isCreated());
            assertThat(count(f, "company_name='Acme'")).isEqualTo(2);
        });
    }

    @Test
    void submitRefusesBrokenOrReservedSiteName_AC_002_3() {
        withMvc(f -> {
            String token = valid(f, "alice@company.test");
            for (String broken : new String[] {"ACME", "Acme-co", "-acme", "acme_co", "", "a".repeat(64)})
                refused(submit(f, token, body(broken)), 400, "siteName", "MSG126");
            for (String reserved : new String[] {"admin", "staging"})
                refused(submit(f, token, body(reserved)), 400, "siteName", "MSG139");
            untouched(f, token);

            submit(f, token, body("a".repeat(63))).andExpect(status().isCreated());
        });
    }

    @Test
    void submitStoresPendingSignupAndConsumesToken_AC_002_7_AC_002_8() {
        withMvc(f -> {
            String token = token(f, "Alice@Acme.Test", "VERIFIED", NOW.plusSeconds(600), true);
            ObjectNode withEmail = body("Acme", "acme").put("email", "mallory@evil.test");
            submit(f, token, withEmail)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email").value("alice@acme.test"));

            var row = f.db().sql("select * from workspace_signup").query().singleRow();
            assertThat(row)
                    .containsEntry("status", "PENDING_APPROVAL")
                    .containsEntry("company_name", "Acme")
                    .containsEntry("site_name", "acme")
                    .containsEntry("email", "alice@acme.test")
                    .containsEntry("google_domain", "acme.test")
                    .containsEntry("mx_not_google", true);
            assertThat(((Timestamp) row.get("submitted_at")).toInstant()).isEqualTo(NOW);
            assertThat(stateOf(f, token)).isEqualTo("CONSUMED");

            submit(f, token, body("acme-2")).andExpect(status().isUnauthorized());
            f.mvc()
                    .perform(get(URL + "/site-names/x").header(TOKEN_HEADER, token))
                    .andExpect(status().isUnauthorized());
            assertThat(count(f, "true")).isEqualTo(1);

            String other = valid(f, "carol@carol.test");
            assertThat(siteAnswerCode(f, other, "acme")).isEqualTo("MSG125");

            assertThat(sent).hasSize(1);
            assertThat(sent.get(0).recipient()).isEqualTo("alice@acme.test");
            assertThat(sent.get(0).bodyText()).contains("acme");
        });
    }

    @Test
    void submitWithoutLiveTokenIs401AndStoresNothing_AC_002_9_E13() {
        withMvc(f -> {
            String email = "alice@company.test";
            var dead = new ArrayList<String>();
            dead.add(null);
            dead.add("unknown-token");
            dead.add(token(f, email, "VERIFIED", NOW.minusNanos(1000), false));
            dead.add(token(f, email, "VERIFIED", NOW, false)); // boundary: live only while verified_until > now
            dead.add(token(f, email, "CONSUMED", NOW.plusSeconds(600), false));
            for (String token : dead) {
                String answer = submit(f, token, body("Acme", "acme"))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.params.reason").value("VERIFY_AGAIN"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
                assertThat(answer).doesNotContain(email);
                if (token != null) assertThat(answer).doesNotContain(token);
                // The token check comes before the body check.
                submit(f, token, body("  ", "ACME"))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.params.reason").value("VERIFY_AGAIN"));
            }
            assertThat(count(f, "true")).isZero();
            assertThat(sent).isEmpty();
        });
    }

    @Test
    void takenBetweenCheckAndSubmitIs409AndKeepsToken_AC_002_10_AC_002_8() {
        withMvc(f -> {
            String token = valid(f, "alice@acme.test");
            signup(f, "Bob Secret Co", "taken-p", "bob1.test", "bob1@x.test", "PENDING_APPROVAL");
            signup(f, "Bob Secret Co", "taken-v", "bob2.test", "bob2@x.test", "PROVISIONING");
            workspace(f, "taken-w", "ws.test");
            f.db().sql("update tenant_workspace set company_name='Bob Secret Co'")
                    .update();
            for (String taken : new String[] {"taken-p", "taken-v", "taken-w"}) {
                String answer = refused(submit(f, token, body(taken)), 409, "siteName", "MSG125");
                assertThat(answer).doesNotContain("bob1@x.test", "bob2@x.test", "Bob Secret Co");
                untouched(f, token);
            }

            signup(f, "Bob Secret Co", "bob-site", "acme.test", "bob@acme.test", "PENDING_APPROVAL");
            String domain = refused(submit(f, token, body("alice-free")), 409, "email", "MSG138");
            assertThat(domain).doesNotContain("bob@acme.test", "Bob Secret Co", "bob-site");
            untouched(f, token);

            // A Workspace of the same domain created after the token was issued.
            String carol = valid(f, "carol@globex.test");
            workspace(f, "globex-co", "globex.test");
            domain = refused(submit(f, carol, body("carol-free")), 409, "email", "MSG138");
            assertThat(domain).doesNotContain("globex-co");
            untouched(f, carol);

            // Closed Sign-ups hold nothing: the same token now gets through.
            f.db().sql("update workspace_signup set status='REJECTED' where site_name in ('bob-site','taken-v')")
                    .update();
            f.db().sql("update workspace_signup set status='REPLACED' where site_name='taken-p'")
                    .update();
            submit(f, token, body("taken-p")).andExpect(status().isCreated());
            assertThat(stateOf(f, token)).isEqualTo("CONSUMED");
        });
    }

    @Test
    void secondSubmitOfSameEmailReplacesPending_AC_002_11() {
        withMvc(f -> {
            String email = "alice@acme.test";
            signup(f, "acme-a", "acme.test", email, "PENDING_APPROVAL");
            signup(f, "acme-r", "acme.test", email, "REJECTED");
            submit(f, valid(f, email), body("acme-b"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email").value(email));

            assertThat(statusOf(f, "acme-a")).isEqualTo("REPLACED");
            assertThat(statusOf(f, "acme-b")).isEqualTo("PENDING_APPROVAL");
            assertThat(statusOf(f, "acme-r")).isEqualTo("REJECTED");
            assertThat(siteAnswerCode(f, valid(f, "carol@carol.test"), "acme-a"))
                    .isNull();

            submit(f, valid(f, email), body("acme-b")).andExpect(status().isCreated());
            assertThat(count(f, "lower(email)='" + email + "' and " + OPEN)).isEqualTo(1);
            assertThat(count(f, "site_name='acme-b' and status='REPLACED'")).isEqualTo(1);
            assertThat(count(f, "site_name='acme-b' and status='PENDING_APPROVAL'"))
                    .isEqualTo(1);
        });
    }

    private String statusOf(Fixture f, String site) {
        return f.db().sql("select status from workspace_signup where site_name=? order by submitted_at desc limit 1")
                .param(site)
                .query(String.class)
                .single();
    }

    @Test
    void provisioningSignupOfSameEmailIs409_AC_002_12() {
        withMvc(f -> {
            String email = "alice@acme.test";
            String token = valid(f, email);
            signup(f, "acme-p", "acme.test", email, "PROVISIONING");
            for (String site : new String[] {"acme-new", "acme-p"}) {
                submit(f, token, body(site))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.params.reason").value("PROVISIONING"));
                untouched(f, token);
                assertThat(statusOf(f, "acme-p")).isEqualTo("PROVISIONING");
            }
        });
    }
}
