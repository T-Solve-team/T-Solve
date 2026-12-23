package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.SignupCodeConfig;
import vn.tsolve.console.controller.SignupController;
import vn.tsolve.console.dto.SignupReceived;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.console.service.impl.MxLookup;
import vn.tsolve.console.service.impl.SignupRateLimiter;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

/** Two submits at once (E3, E14). The service is called directly: no HTTP, no sleeps, a barrier starts both. */
class SignupHoldRaceIT {
    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");
    private static final int ROUNDS = 5;
    private static final String INDEX_RACE_CO = "Index Race Co";
    private final List<OutboundEmail> sent = Collections.synchronizedList(new ArrayList<>());
    private WebApplicationContextRunner runner;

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
                        "tsolve.registry.url=" + PostgresTestBase.emptyDatabase("signup_hold_race"),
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
        void run(SignupService service, JdbcClient db) throws Exception;
    }

    private void withService(Body test) {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            test.run(context.getBean(SignupService.class), context.getBean("registryJdbcClient", JdbcClient.class));
        });
    }

    private String token(JdbcClient db, String email) {
        String token = UUID.randomUUID().toString();
        db.sql("""
                     insert into signup_email_code
                     (attempt_id,email,code_hash,link_token_hash,verification_token_hash,created_at,expires_at,state,verified_until,mx_not_google)
                     values (?,?,?,?,?,?,?,'VERIFIED',?,false)
                     """)
                .params(
                        UUID.randomUUID(),
                        email,
                        "c",
                        UUID.randomUUID().toString(),
                        SessionTestFixtures.sha256Hex(token),
                        Timestamp.from(NOW.minusSeconds(60)),
                        Timestamp.from(NOW.plusSeconds(3600)),
                        Timestamp.from(NOW.plusSeconds(600)))
                .update();
        return token;
    }

    private void pending(JdbcClient db, String site, String domain, String email) {
        db.sql(
                        "insert into workspace_signup (status,company_name,site_name,google_domain,email,mx_not_google,submitted_at) values ('PENDING_APPROVAL','Old Co',?,?,?,false,now())")
                .params(site, domain, email)
                .update();
    }

    /** Both calls start at the same moment; a failure comes back as a value, never as a lost exception. */
    private List<Object> race(Supplier<?> first, Supplier<?> second) throws Exception {
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var results = new ArrayList<Object>();
            for (Future<Object> done : pool.invokeAll(List.of(attempt(first, barrier), attempt(second, barrier))))
                results.add(done.get());
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<Object> attempt(Supplier<?> call, CyclicBarrier barrier) {
        return () -> {
            barrier.await();
            try {
                return call.get();
            } catch (Throwable failure) {
                return failure;
            }
        };
    }

    private long received(List<Object> results) {
        return results.stream().filter(SignupReceived.class::isInstance).count();
    }

    private SignupProblem refusal(List<Object> results) {
        var refusals =
                results.stream().filter(r -> !(r instanceof SignupReceived)).toList();
        assertThat(refusals).as("results %s", results).hasSize(1).first().isInstanceOf(SignupProblem.class);
        return (SignupProblem) refusals.get(0);
    }

    private void conflict(SignupProblem problem, String field, String code) {
        assertThat(problem.getStatusCode().value()).isEqualTo(409);
        var errors = (List<?>) problem.getBody().getProperties().get("fieldErrors");
        var first = (ProblemDetails.FieldError) errors.get(0);
        assertThat(first.field()).isEqualTo(field);
        assertThat(first.code()).isEqualTo(code);
    }

    private int count(JdbcClient db, String where) {
        return db.sql("select count(*) from workspace_signup where " + where)
                .query(Integer.class)
                .single();
    }

    private String state(JdbcClient db, String token) {
        return db.sql("select state from signup_email_code where verification_token_hash=?")
                .param(SessionTestFixtures.sha256Hex(token))
                .query(String.class)
                .single();
    }

    private long emailsTo(String recipient) {
        synchronized (sent) {
            return sent.stream().filter(m -> m.recipient().equals(recipient)).count();
        }
    }

    /**
     * Test-only fixture: before a Sign-up of "Index Race Co" is inserted, another email's open Sign-up takes its site
     * name or its domain. The application pre-checks have passed by then, so only the unique index can refuse.
     */
    private void holderTrigger(JdbcClient db, String taking) {
        db.sql("""
                create function index_race_holder() returns trigger language plpgsql as $$
                begin
                  if new.company_name = 'Index Race Co' then
                    insert into workspace_signup (status,company_name,site_name,google_domain,email,mx_not_google,submitted_at)
                    values ('PENDING_APPROVAL','Holder',
                            case when tg_argv[0] = 'site' then new.site_name else 'holder-site' end,
                            case when tg_argv[0] = 'domain' then new.google_domain else 'holder.test' end,
                            'holder@holder.test', false, now());
                  end if;
                  return new;
                end $$
                """).update();
        db.sql(
                        "create trigger index_race_holder before insert on workspace_signup for each row execute function index_race_holder('"
                                + taking
                                + "')")
                .update();
    }

    @Test
    void twoSubmitsOfSameSiteNameLetOneIn_AC_002_8_AC_002_10_E3() {
        withService((service, db) -> {
            for (int i = 0; i < ROUNDS; i++) {
                String site = "race-" + i;
                String a = token(db, "a" + i + "@da" + i + ".test");
                String b = token(db, "b" + i + "@db" + i + ".test");
                var results = race(
                        () -> service.submit(a, new SignupSubmit("Race Co", site)),
                        () -> service.submit(b, new SignupSubmit("Race Co", site)));
                assertThat(received(results)).as("results %s", results).isEqualTo(1);
                conflict(refusal(results), "siteName", "MSG125");
                assertThat(count(db, "site_name='" + site + "' and status='PENDING_APPROVAL'"))
                        .isEqualTo(1);
            }

            pending(db, "old", "idx.test", "alice@idx.test");
            String token = token(db, "alice@idx.test");
            holderTrigger(db, "site");
            sent.clear();
            assertThatThrownBy(() -> service.submit(token, new SignupSubmit(INDEX_RACE_CO, "index-site")))
                    .isInstanceOfSatisfying(SignupProblem.class, p -> conflict(p, "siteName", "MSG125"));
            db.sql("drop trigger index_race_holder on workspace_signup").update();
            assertThat(count(db, "site_name='index-site' or email='holder@holder.test'"))
                    .isZero();
            assertThat(count(db, "site_name='old' and status='PENDING_APPROVAL'"))
                    .isEqualTo(1);
            assertThat(state(db, token)).isEqualTo("VERIFIED");
            assertThat(emailsTo("alice@idx.test")).isZero();
        });
    }

    @Test
    void twoSubmitsOfSameDomainLetOneIn_AC_002_8_AC_002_10_E3() {
        withService((service, db) -> {
            for (int i = 0; i < ROUNDS; i++) {
                int n = i;
                String domain = "acme" + i + ".test";
                String alice = token(db, "alice@" + domain);
                String bob = token(db, "bob@" + domain);
                var results = race(
                        () -> service.submit(alice, new SignupSubmit("Alice Co", "alice-site-" + n)),
                        () -> service.submit(bob, new SignupSubmit("Bob Co", "bob-site-" + n)));
                assertThat(received(results)).as("results %s", results).isEqualTo(1);
                conflict(refusal(results), "email", "MSG138");
                assertThat(count(db, "google_domain='" + domain + "' and status='PENDING_APPROVAL'"))
                        .isEqualTo(1);
            }

            pending(db, "old", "idx.test", "alice@idx.test");
            String token = token(db, "alice@idx.test");
            holderTrigger(db, "domain");
            sent.clear();
            assertThatThrownBy(() -> service.submit(token, new SignupSubmit(INDEX_RACE_CO, "index-site")))
                    .isInstanceOfSatisfying(SignupProblem.class, p -> conflict(p, "email", "MSG138"));
            db.sql("drop trigger index_race_holder on workspace_signup").update();
            assertThat(count(db, "site_name='index-site' or email='holder@holder.test'"))
                    .isZero();
            assertThat(count(db, "site_name='old' and status='PENDING_APPROVAL'"))
                    .isEqualTo(1);
            assertThat(state(db, token)).isEqualTo("VERIFIED");
            assertThat(emailsTo("alice@idx.test")).isZero();
        });
    }

    @Test
    void sameTokenSubmittedTwiceAtOnceStoresOne_AC_002_9_E3_E14() {
        withService((service, db) -> {
            for (int i = 0; i < ROUNDS; i++) {
                String email = "alice" + i + "@acme" + i + ".test";
                String token = token(db, email);
                var body = new SignupSubmit("Acme", "acme-" + i);
                var results = race(() -> service.submit(token, body), () -> service.submit(token, body));
                assertThat(received(results)).as("results %s", results).isEqualTo(1);
                var refused = refusal(results);
                assertThat(refused.getStatusCode().value()).isEqualTo(401);
                assertThat((Map<String, Object>)
                                refused.getBody().getProperties().get("params"))
                        .containsEntry("reason", "VERIFY_AGAIN");
                assertThat(count(db, "email='" + email + "'")).isEqualTo(1);
                assertThat(emailsTo(email)).isEqualTo(1);
                assertThat(state(db, token)).isEqualTo("CONSUMED");
            }
        });
    }

    @Test
    void sameEmailTwoTokensAtOnceLaterReplaces_AC_002_11_E3_E14() {
        withService((service, db) -> {
            for (int i = 0; i < ROUNDS; i++) {
                String email = "alice" + i + "@acme" + i + ".test";
                String first = token(db, email);
                String second = token(db, email);
                var one = new SignupSubmit("Acme", "first-" + i);
                var two = new SignupSubmit("Acme", "second-" + i);
                var results = race(() -> service.submit(first, one), () -> service.submit(second, two));
                assertThat(received(results)).as("results %s", results).isEqualTo(2);
                assertThat(count(db, "email='" + email + "' and status='PENDING_APPROVAL'"))
                        .isEqualTo(1);
                assertThat(count(db, "email='" + email + "' and status='REPLACED'"))
                        .isEqualTo(1);
                assertThat(state(db, first)).isEqualTo("CONSUMED");
                assertThat(state(db, second)).isEqualTo("CONSUMED");
                assertThat(emailsTo(email)).isEqualTo(2);
            }
        });
    }
}
