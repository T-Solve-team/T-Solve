package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.dto.SignupCodeCheck;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.service.SignupCodeService;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupCodeCleanupJob;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupCodeIT {
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00.123456789Z");
    private static final String ADDRESS = "alice@company.test";
    private static final String IP = "192.0.2.1";
    private final List<OutboundEmail> sent = new ArrayList<>();
    private final SignupRateLimiter limits = mock(SignupRateLimiter.class);
    private final MxLookup mx = mock(MxLookup.class);
    private WebApplicationContextRunner runner;
    private JdbcClient jdbc;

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
                        "tsolve.registry.url=" + PostgresTestBase.emptyDatabase("signup_code"),
                        "tsolve.registry.username=" + PostgresTestBase.REGISTRY_USER,
                        "tsolve.registry.password=" + PostgresTestBase.REGISTRY_PASSWORD,
                        "tsolve.registry.secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "tsolve.console.signup-token-secret=test-secret",
                        "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.example.test")
                .withBean(TenantContext.class, () -> mock(TenantContext.class))
                .withBean(EmailOutboxService.class, () -> outbox)
                .withBean(MxLookup.class, () -> mx)
                .withBean(SignupRateLimiter.class, () -> limits)
                .withBean(Clock.class, () -> Clock.fixed(NOW, ZoneOffset.UTC))
                .withUserConfiguration(
                        RegistryDataSourceConfig.class,
                        ConsoleConfig.class,
                        SignupCodeConfig.class,
                        SignupController.class);
    }

    private void withService(java.util.function.Consumer<SignupCodeService> test) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            jdbc = context.getBean("registryJdbcClient", JdbcClient.class);
            test.accept(context.getBean(SignupCodeService.class));
        });
    }

    private String link(int i) {
        return sent.get(i).bodyText().split("/links/")[1].strip();
    }

    private String code(int i) {
        return sent.get(i).subject().substring(0, 6);
    }

    private void refused(SignupCodeService service, UUID id, String code, String reason) {
        assertThatThrownBy(() -> service.verify(new SignupCodeCheck(id.toString(), code)))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode().value()).isEqualTo(422);
                    assertThat(p.getBody().getProperties().get("params"))
                            .asString()
                            .contains(reason);
                });
    }

    @Test
    void sameResponseAcrossDomainStates_AC_001_2() {
        runner.run(context -> {
            var db = context.getBean("registryJdbcClient", JdbcClient.class);
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(SignupController.class))
                    .build();
            for (int i = 0; i < 3; i++) {
                if (i == 1)
                    db.sql(
                                    "insert into workspace_signup (status,company_name,site_name,google_domain,email,mx_not_google,submitted_at) values ('PENDING_APPROVAL','Co','co','company.test','other@company.test',false,now())")
                            .update();
                if (i == 2) {
                    db.sql("update workspace_signup set status='APPROVED'").update();
                    db.sql(
                                    "insert into tenant_workspace (site_name,company_name,status,db_name,db_user,db_password,schema_version,google_domain) values ('co','Co','ACTIVE','db_co','u','p','v','company.test')")
                            .update();
                }
                assertCodeAccepted(mvc);
            }
            assertThat(sent).hasSize(3);
        });
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void acceptsCodeRequestWithoutLoggingAddressWhenQueueFails_AC_001_1_AC_003_4(CapturedOutput logs) {
        runner.run(context -> {
            var outbox = context.getBean(EmailOutboxService.class);
            doThrow(new IllegalStateException("Cannot queue for " + ADDRESS))
                    .when(outbox)
                    .queuePlatform(any());
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(SignupController.class))
                    .build();

            assertCodeAccepted(mvc);

            verify(outbox).queuePlatform(any());
            assertThat(logs.getAll()).doesNotContain(ADDRESS);
        });
    }

    private void assertCodeAccepted(MockMvc mvc) throws Exception {
        String body = mvc.perform(post("/api/v1/signups/codes")
                        .contentType("application/json")
                        .content("{\"email\":\"" + ADDRESS + "\"}"))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = new ObjectMapper().readTree(body).get("attemptId").asText();
        assertThat(body.replace(UUID.fromString(id).toString(), "ID"))
                .isEqualTo("{\"attemptId\":\"ID\",\"maskedEmail\":\"a***@company.test\"}");
    }

    @Test
    void replacesSendsAndPersistsMxAfterLimit_AC_001_1_AC_001_8_AC_001_14_AC_001_19_BUG_522() {
        withService(service -> {
            doThrow(SignupProblem.limited(30)).when(limits).emailCheck(IP);
            assertThatThrownBy(() -> service.check(ADDRESS, IP)).isInstanceOf(SignupProblem.class);
            when(mx.notGoogle("company.test")).thenReturn(true);
            var first = service.request(ADDRESS, IP);
            var next = service.request(ADDRESS, IP);
            assertThat(next.attemptId()).isNotEqualTo(first.attemptId());
            assertThat(jdbc.sql("select mx_not_google from signup_email_code")
                            .query(Boolean.class)
                            .list())
                    .containsExactly(true, true);
            refused(service, first.attemptId(), code(0), "REPLACED");
            assertThat(service.link(link(0)).toString()).contains("reason=replaced");
            jdbc.sql("update signup_email_code set expires_at=created_at where state='SENT'")
                    .update();
            refused(service, next.attemptId(), code(1), "EXPIRED");
            assertThat(service.link(link(1)).toString()).contains("reason=expired");
        });
    }

    @Test
    void fifthWrongLocksBothPaths_AC_001_7_AC_001_8_AC_001_10() {
        withService(service -> {
            var id = service.request(ADDRESS, IP).attemptId();
            var wrong = code(0).equals("111111") ? "222222" : "111111";
            for (int i = 4; i > 0; i--) refused(service, id, wrong, "triesLeft=" + i);
            refused(service, id, wrong, "LOCKED");
            refused(service, id, code(0), "LOCKED");
            assertThat(service.link(link(0)).toString()).contains("reason=locked");
            assertThat(jdbc.sql("select wrong_tries from signup_email_code")
                            .query(Integer.class)
                            .single())
                    .isEqualTo(5);
        });
    }

    @Test
    void codeConsumesLinkAndTokenExpires_AC_001_6_AC_001_8_AC_001_15() {
        withService(service -> {
            var id = service.request(ADDRESS, IP).attemptId();
            String token =
                    service.verify(new SignupCodeCheck(id.toString(), code(0))).verificationToken();
            assertThat(token).matches("[a-zA-Z0-9_-]{43}");
            assertThat(service.poll(id.toString()).verificationToken()).isEqualTo(token);
            assertThat(jdbc.sql("select verification_token_hash from signup_email_code")
                            .query(String.class)
                            .single())
                    .isEqualTo(SessionTestFixtures.sha256Hex(token));
            assertThat(service.link(link(0)).toString()).contains("reason=used");
            refused(service, id, code(0), "USED");
            jdbc.sql("update signup_email_code set verified_until=created_at").update();
            assertThat(service.poll(id.toString()).verified()).isFalse();
        });
    }

    @Test
    void linkAndPollShareToken_AC_001_9_AC_001_10_AC_001_11() {
        withService(service -> {
            String id = service.request(ADDRESS, IP).attemptId().toString();
            assertThat(service.poll(id).verified()).isFalse();
            String redirect = service.link(link(0)).toString();
            var poll = service.poll(id);
            assertThat(poll.verified()).isTrue();
            assertThat(redirect).isEqualTo("/signup/company#token=" + poll.verificationToken());
            assertThat(service.link(link(0)).toString()).isEqualTo("/signup/link?reason=used&email=a***@company.test");
            assertThat(service.link("unknown").toString()).isEqualTo("/signup/link?reason=unknown");
        });
    }

    @Test
    void removesOnlyInvalidForTwentyFourHours_AC_001_15() {
        runner.run(context -> {
            var service = context.getBean(SignupCodeService.class);
            service.request(ADDRESS, IP);
            service.request(ADDRESS, IP);
            var db = context.getBean("registryJdbcClient", JdbcClient.class);
            db.sql("update signup_email_code set expires_at=created_at-interval '25 hours' where state='REPLACED'")
                    .update();
            context.getBean(SignupCodeCleanupJob.class).cleanup();
            assertThat(db.sql("select state from signup_email_code")
                            .query(String.class)
                            .list())
                    .containsExactly("SENT");
        });
    }
}
