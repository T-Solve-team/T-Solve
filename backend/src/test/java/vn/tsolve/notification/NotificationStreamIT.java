package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.tsolve.identity.session.SessionTestFixtures.SESSION_COOKIE;
import static vn.tsolve.identity.session.SessionTestFixtures.url;

import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.session.SessionEnded;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.identity.session.WebSession;
import vn.tsolve.identity.session.WebSessionFilter;
import vn.tsolve.identity.session.WebSessionStore;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.identity.signin.port.InMemoryWorkspaceLookup;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.impl.NotificationStreamServiceImpl;

/**
 * The unread-count stream (STORY-002, STORY-007): real PostgreSQL LISTEN/NOTIFY in two tenant databases, real Redis
 * sessions, the real session filter. A second replica is a second {@link NotificationStreamServiceImpl} with its own
 * LISTEN connection; the worker is a writer with no session.
 */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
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
            "DB_PASSWORD=unused",
            "tsolve.notification.stream.heartbeat=PT1S"
        })
// Boot formats deferred diagnostics inside perform(), racing the SSE sender's first header write (BUG-197/289).
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TwoTenantDatabases.class, SessionTestFixtures.Beans.class, NotificationStreamIT.Fixtures.class})
class NotificationStreamIT {

    private static final String STREAM = "/api/v1/notifications/stream";
    private static final String READ_ALL = "/api/v1/notifications/read-all";
    private static final Pattern COUNT = Pattern.compile("event:unread-count\ndata:\\{\"count\":(\\d+)}\n\n");
    private static final Pattern PAYLOAD = Pattern.compile("[0-9a-f-]{36}(,[0-9a-f-]{36})*");
    private static final long BUDGET_MS = 5_000;
    private static final String ACME_HOST = InMemoryWorkspaceLookup.ACME.siteHost();
    private static final String BETA_HOST = InMemoryWorkspaceLookup.BETA.siteHost();
    private static final String SECRET_TITLE = "Secret title of a solution";
    private static final String SECRET_TEXT = "Secret reviewer comment";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private WebSessionStore store;

    @Autowired
    private SessionTestFixtures.MutableClock clock;

    @Autowired
    private InMemoryWorkspaceLookup workspaces;

    @Autowired
    private org.springframework.data.redis.core.StringRedisTemplate redis;

    @Autowired
    private TenantContext tenant;

    @Autowired
    private NotificationService notifications;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private NotificationRepository repository;

    @Autowired
    private SessionStatusService sessions;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private PlatformTransactionManager transactions;

    private final UUID account = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final List<String> cookies = new ArrayList<>();
    private final List<NotificationStreamServiceImpl> replicas = new ArrayList<>();

    @DynamicPropertySource
    static void redisProps(DynamicPropertyRegistry registry) {
        SessionTestFixtures.registerRedis(registry);
    }

    @BeforeEach
    void seed() {
        clock.reset();
        workspaces.reset();
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            for (var id : List.of(account, other)) {
                db.update(
                        "INSERT INTO app_user (id, email, full_name, status, created_at)"
                                + " VALUES (?, ?, 'Lan', 'ACTIVE', now())",
                        id,
                        id + "@stream.example");
            }
        }
    }

    @AfterEach
    void cleanUp() {
        for (var cookie : cookies) {
            end(cookie);
        }
        replicas.forEach(NotificationStreamServiceImpl::shutdown);
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", account, other);
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", account, other);
        }
    }

    // ---- AC-002.6 ----

    @Test
    void AC_002_6_requiresWorkspaceSession() throws Exception {
        mvc.perform(get(url(ACME_HOST, STREAM)).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"))
                .andExpect(request().asyncNotStarted());

        // a cookie that names no session
        mvc.perform(get(url(ACME_HOST, STREAM))
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .cookie(new Cookie(SESSION_COOKIE, SessionTestFixtures.randomCookieValue())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));

        // a session past its idle limit
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        clock.advance(Duration.ofMinutes(61));
        mvc.perform(get(url(ACME_HOST, STREAM))
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .cookie(session(cookie)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"))
                .andExpect(request().asyncNotStarted());
    }

    // ---- AC-002.7 ----

    @Test
    void AC_002_7_emitsInitialCountAnd25SecondComments() throws Exception {
        assertThat(NotificationStreamServiceImpl.DEFAULT_HEARTBEAT).isEqualTo(Duration.ofSeconds(25));
        var db = TwoTenantDatabases.tenantA();
        insert(db, account, false);
        insert(db, account, false);
        insert(db, account, true);
        insert(db, other, false);
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);

        var stream = open(ACME_HOST, cookie, true);
        awaitCounts(stream, 1);
        assertThat(stream.counts()).containsExactly(2);

        // the test sets a 1 second heartbeat; the default is the 25 seconds above
        awaitUntil(() -> countOf(stream.body(), ":hb") >= 2, BUDGET_MS);
        assertThat(stream.result.getResponse().getContentType()).startsWith("text/event-stream");
        // nothing changed, so no second count was sent
        assertThat(stream.counts()).containsExactly(2);
        assertThat(stream.body()).doesNotContain("title").doesNotContain("@");
    }

    // ---- AC-002.8 ----

    @Test
    void AC_002_8_pushesWebAndWorkerCommitsAcrossReplicasWithinFiveSeconds() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var first = insert(db, account, false);
        insert(db, account, false);
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);

        // replica A is the application itself, reached over HTTP; replica B is a second service with its own LISTEN
        var replicaA = open(ACME_HOST, cookie, true);
        var replicaB = replica();
        var captured = replicaB.subscribe(InMemoryWorkspaceLookup.ACME.id(), account, store.sessionIdOf(cookie));
        awaitCounts(replicaA, 1);
        awaitCountsOf(captured, 1);
        assertThat(replicaA.counts()).containsExactly(2);
        assertThat(captured.counts()).containsExactly(2);

        // the worker stores a notification: no session, no HTTP
        long start = System.nanoTime();
        tenant.runIn(
                InMemoryWorkspaceLookup.ACME.id(),
                () -> notifications.notify(
                        Set.of(account),
                        NotificationType.SOLUTION_REJECTED,
                        new NotificationTarget(
                                NotificationTargetType.SOLUTION,
                                UUID.randomUUID().toString(),
                                "Title",
                                null,
                                null,
                                null),
                        null,
                        null));
        awaitCounts(replicaA, 2);
        awaitCountsOf(captured, 2);
        assertWithin(start);
        assertThat(replicaA.counts()).containsExactly(2, 3);
        assertThat(captured.counts()).containsExactly(2, 3);

        // the web marks one notification as read
        start = System.nanoTime();
        mvc.perform(post(url(ACME_HOST, "/api/v1/notifications/" + first + "/read"))
                        .with(csrf())
                        .cookie(session(cookie))
                        .header(WebSessionFilter.BACKGROUND_HEADER, "1"))
                .andExpect(status().isNoContent());
        awaitCounts(replicaA, 3);
        awaitCountsOf(captured, 3);
        assertWithin(start);
        assertThat(replicaA.counts()).containsExactly(2, 3, 2);
        assertThat(captured.counts()).containsExactly(2, 3, 2);

        // the web marks all as read
        start = System.nanoTime();
        mvc.perform(post(url(ACME_HOST, READ_ALL))
                        .with(csrf())
                        .cookie(session(cookie))
                        .header(WebSessionFilter.BACKGROUND_HEADER, "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        awaitCounts(replicaA, 4);
        awaitCountsOf(captured, 4);
        assertWithin(start);
        assertThat(replicaA.counts()).containsExactly(2, 3, 2, 0);
        assertThat(captured.counts()).containsExactly(2, 3, 2, 0);

        // a reconnect gets the current count at once
        var reconnected = open(ACME_HOST, cookie, true);
        awaitCounts(reconnected, 1);
        assertThat(reconnected.counts()).containsExactly(0);
    }

    @Test
    void AC_002_8_recoversASuppressedPublishWithinFiveSeconds() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var row = insert(db, account, false);
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var stream = open(ACME_HOST, cookie, true);
        awaitCounts(stream, 1);
        assertThat(stream.counts()).containsExactly(1);

        // committed straight in SQL: no pg_notify is ever sent for these changes
        long start = System.nanoTime();
        insert(db, account, false);
        awaitCounts(stream, 2);
        assertWithin(start);
        assertThat(stream.counts()).containsExactly(1, 2);

        start = System.nanoTime();
        db.update("UPDATE notification SET read_at = now() WHERE notification_id = ?::uuid", row);
        awaitCounts(stream, 3);
        assertWithin(start);
        assertThat(stream.counts()).containsExactly(1, 2, 1);
    }

    @Test
    void AC_002_8_releasesTheListenerWhenTheLastStreamCloses() throws Exception {
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var replicaB = replica();
        var captured = replicaB.subscribe(InMemoryWorkspaceLookup.ACME.id(), account, store.sessionIdOf(cookie));
        awaitCountsOf(captured, 1);
        assertThat(listenSessions(TwoTenantDatabases.tenantA())).isPositive();

        end(cookie);
        awaitUntil(() -> captured.completed, BUDGET_MS);
        replicaB.shutdown();
        awaitUntil(() -> listenSessions(TwoTenantDatabases.tenantA()) == 0, 10_000);
    }

    // ---- AC-002.10 ----

    @Test
    void AC_002_10_returns401OnInvalidStreamHandshakeAndClosesEndedSessionsAcrossReplicas() throws Exception {
        for (var header : List.of(true, false)) {
            var builder = get(url(ACME_HOST, STREAM)).accept(MediaType.TEXT_EVENT_STREAM);
            if (header) {
                builder.header(WebSessionFilter.BACKGROUND_HEADER, "1");
            }
            mvc.perform(builder)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("MSG07"))
                    .andExpect(request().asyncNotStarted());
        }

        // another replica ends the session: only Redis changes here, no event reaches this process
        var remote = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var httpStream = open(ACME_HOST, remote, true);
        var captured = replica().subscribe(InMemoryWorkspaceLookup.ACME.id(), account, store.sessionIdOf(remote));
        awaitCounts(httpStream, 1);
        awaitCountsOf(captured, 1);
        store.end(remote);
        long start = System.nanoTime();
        httpStream.awaitCompleted();
        awaitUntil(() -> captured.completed, BUDGET_MS);
        assertWithin(start);

        // a logout on this replica closes at once, without waiting for a heartbeat
        var local = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var localStream = open(ACME_HOST, local, true);
        awaitCounts(localStream, 1);
        assertThat(store.end(local)).isTrue();
        events.publishEvent(new SessionEnded(
                account, InMemoryWorkspaceLookup.ACME.id(), store.sessionIdOf(local), SessionEnded.Reason.LOGOUT));
        localStream.awaitCompleted();

        // another Account's stream of the same Workspace stays open
        var kept = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), other);
        var keptStream = open(ACME_HOST, kept, true);
        awaitCounts(keptStream, 1);
        awaitUntil(() -> countOf(keptStream.body(), ":hb") >= 2, BUDGET_MS);
    }

    @Test
    void AC_002_10_backgroundHandshakeAndReconnectPreserveSessionIdleTime() throws Exception {
        var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var created = store.find(cookie).orElseThrow().lastActivityAt();

        clock.advance(Duration.ofMinutes(30));
        var first = open(ACME_HOST, cookie, true);
        awaitCounts(first, 1);
        assertThat(store.find(cookie).orElseThrow().lastActivityAt()).isEqualTo(created);

        // a reconnect 20 minutes later; the heartbeats and count sends in between touched nothing either
        clock.advance(Duration.ofMinutes(20));
        var second = open(ACME_HOST, cookie, true);
        awaitCounts(second, 1);
        insert(TwoTenantDatabases.tenantA(), account, false);
        awaitCounts(second, 2);
        awaitUntil(() -> countOf(second.body(), ":hb") >= 1, BUDGET_MS);
        assertThat(store.find(cookie).orElseThrow().lastActivityAt()).isEqualTo(created);

        // 65 minutes after the last real activity the background streams did not keep the session alive
        clock.advance(Duration.ofMinutes(15));
        first.awaitCompleted();
        second.awaitCompleted();
        mvc.perform(get(url(ACME_HOST, STREAM))
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .cookie(session(cookie))
                        .header(WebSessionFilter.BACKGROUND_HEADER, "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));

        // without the header the handshake is real activity and moves the idle time
        var foreground = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), other);
        var begin = store.find(foreground).orElseThrow().lastActivityAt();
        clock.advance(Duration.ofMinutes(10));
        open(ACME_HOST, foreground, false);
        assertThat(store.find(foreground).orElseThrow().lastActivityAt()).isEqualTo(begin.plus(Duration.ofMinutes(10)));
    }

    // ---- AC-007.1 ----

    @Test
    void AC_007_1_scopesStreamToSession() throws Exception {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        insert(acme, account, false);
        insert(acme, other, false);
        insert(acme, other, false);
        // the same Account UUID in the other Workspace
        for (int i = 0; i < 5; i++) {
            insert(beta, account, false);
        }
        var acmeCookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
        var betaCookie = signIn(BETA_HOST, InMemoryWorkspaceLookup.BETA.id(), account);

        var acmeStream = open(ACME_HOST, acmeCookie, true);
        var betaStream = open(BETA_HOST, betaCookie, true);
        awaitCounts(acmeStream, 1);
        awaitCounts(betaStream, 1);
        assertThat(acmeStream.counts()).containsExactly(1);
        assertThat(betaStream.counts()).containsExactly(5);

        // another Account's change and the other Workspace's change never reach this stream
        store(InMemoryWorkspaceLookup.ACME.id(), other);
        store(InMemoryWorkspaceLookup.BETA.id(), account);
        awaitCounts(betaStream, 2);
        assertThat(betaStream.counts()).containsExactly(5, 6);
        store(InMemoryWorkspaceLookup.ACME.id(), account);
        awaitCounts(acmeStream, 2);
        assertThat(acmeStream.counts()).containsExactly(1, 2);

        // a session of one Workspace does not open the stream of another
        mvc.perform(get(url(BETA_HOST, STREAM))
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .cookie(session(acmeCookie)))
                .andExpect(status().isUnauthorized());
    }

    // ---- AC-007.6 ----

    @Test
    void AC_007_6_isolatesCountsAndPublishesRecipientIdsOnly() throws Exception {
        var payloads = new CopyOnWriteArrayList<String>();
        var stop = new CountDownLatch(1);
        var listening = new CountDownLatch(1);
        Thread listener = new Thread(() -> {
            try (Connection connection =
                            TwoTenantDatabases.tenantA().getDataSource().getConnection();
                    Statement statement = connection.createStatement()) {
                statement.execute("LISTEN notification_changed");
                listening.countDown();
                while (stop.getCount() > 0) {
                    PGNotification[] received =
                            connection.unwrap(PGConnection.class).getNotifications(100);
                    if (received != null) {
                        for (PGNotification notification : received) {
                            payloads.add(notification.getParameter());
                        }
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        listener.start();
        try {
            assertThat(listening.await(5, TimeUnit.SECONDS)).isTrue();
            var cookie = signIn(ACME_HOST, InMemoryWorkspaceLookup.ACME.id(), account);
            var stream = open(ACME_HOST, cookie, true);
            awaitCounts(stream, 1);

            tenant.runIn(
                    InMemoryWorkspaceLookup.ACME.id(),
                    () -> notifications.notify(
                            Set.of(account, other),
                            NotificationType.SOLUTION_REJECTED,
                            new NotificationTarget(
                                    NotificationTargetType.SOLUTION,
                                    UUID.randomUUID().toString(),
                                    SECRET_TITLE,
                                    null,
                                    null,
                                    null),
                            SECRET_TEXT,
                            null));
            awaitCounts(stream, 2);
            mvc.perform(post(url(ACME_HOST, READ_ALL))
                            .with(csrf())
                            .cookie(session(cookie))
                            .header(WebSessionFilter.BACKGROUND_HEADER, "1"))
                    .andExpect(status().isOk());
            awaitCounts(stream, 3);

            // a sender that rolls back signals nothing and changes no count
            int before = payloads.size();
            tenant.runIn(InMemoryWorkspaceLookup.ACME.id(), () -> new TransactionTemplate(transactions)
                    .executeWithoutResult(status -> {
                        notifications.notify(
                                Set.of(account),
                                NotificationType.SOLUTION_REJECTED,
                                new NotificationTarget(
                                        NotificationTargetType.SOLUTION,
                                        UUID.randomUUID().toString(),
                                        "Rolled back",
                                        null,
                                        null,
                                        null),
                                null,
                                null);
                        status.setRollbackOnly();
                    }));
            Thread.sleep(2_500);
            assertThat(payloads).hasSize(before);
            assertThat(stream.counts()).containsExactly(0, 1, 0);

            assertThat(payloads).isNotEmpty();
            for (String payload : payloads) {
                assertThat(payload).matches(PAYLOAD);
                assertThat(payload)
                        .doesNotContain(SECRET_TITLE)
                        .doesNotContain(SECRET_TEXT)
                        .doesNotContain("@");
            }
            // the first store named both recipients, only by id
            assertThat(payloads).anyMatch(p -> p.contains(account.toString()) && p.contains(other.toString()));
            // the stream carries the count alone
            assertThat(stream.body())
                    .doesNotContain(SECRET_TITLE)
                    .doesNotContain(SECRET_TEXT)
                    .doesNotContain(account.toString())
                    .doesNotContain("@");
            // the other recipient's count is never sent to this stream
            assertThat(TwoTenantDatabases.tenantA()
                            .queryForObject(
                                    "SELECT count(*) FROM notification WHERE recipient_account_id = ? AND read_at IS NULL",
                                    Integer.class,
                                    other))
                    .isEqualTo(1);
        } finally {
            stop.countDown();
            listener.join(5_000);
        }
    }

    // ---- helpers ----

    private void store(UUID workspace, UUID recipient) {
        tenant.runIn(
                workspace,
                () -> notifications.notify(
                        Set.of(recipient),
                        NotificationType.SOLUTION_REJECTED,
                        new NotificationTarget(
                                NotificationTargetType.SOLUTION,
                                UUID.randomUUID().toString(),
                                "Title",
                                null,
                                null,
                                null),
                        null,
                        null));
    }

    private String signIn(String host, UUID workspaceId, UUID accountId) {
        var cookie = store.create(new WebSession(
                WebSession.Kind.WORKSPACE,
                workspaceId,
                accountId,
                null,
                host,
                "hint",
                clock.instant(),
                clock.instant()));
        cookies.add(cookie);
        return cookie;
    }

    private void end(String cookie) {
        var found = store.find(cookie);
        boolean claimed = store.end(cookie);
        if (claimed && found.isPresent()) {
            events.publishEvent(new SessionEnded(
                    found.get().accountId(),
                    found.get().workspaceId(),
                    store.sessionIdOf(cookie),
                    SessionEnded.Reason.LOGOUT));
        }
    }

    private static Cookie session(String value) {
        return new Cookie(SESSION_COOKIE, value);
    }

    private static String insert(JdbcTemplate db, UUID recipient, boolean read) {
        return db.queryForObject("""
                INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title, read_at)
                VALUES (?, 'SOLUTION_REJECTED', 'SOLUTION', ?, 'Target title', CASE WHEN ? THEN now() END)
                RETURNING notification_id::text
                """, String.class, recipient, UUID.randomUUID().toString(), read);
    }

    private static int listenSessions(JdbcTemplate db) {
        return db.queryForObject(
                "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
                        + " AND query = 'LISTEN notification_changed'",
                Integer.class);
    }

    private static void assertWithin(long startNanos) {
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        assertThat(elapsedMs).as("ms from the commit to the push").isLessThan(BUDGET_MS);
    }

    private HttpStream open(String host, String cookie, boolean background) throws Exception {
        var builder = get(url(host, STREAM)).accept(MediaType.TEXT_EVENT_STREAM).cookie(session(cookie));
        if (background) {
            builder.header(WebSessionFilter.BACKGROUND_HEADER, "1");
        }
        MvcResult result =
                mvc.perform(builder).andExpect(request().asyncStarted()).andReturn();
        return new HttpStream(result);
    }

    private CapturingService replica() {
        var created = new AtomicReference<CapturingEmitter>();
        var service = new NotificationStreamServiceImpl(
                dataSource, tenant, repository, sessions, Duration.ofSeconds(1), Duration.ofSeconds(2), timeout -> {
                    var emitter = new CapturingEmitter();
                    created.set(emitter);
                    return emitter;
                });
        replicas.add(service);
        return new CapturingService(service, created);
    }

    /** Wraps a replica so a test gets the emitter of its one subscription. */
    private record CapturingService(NotificationStreamServiceImpl service, AtomicReference<CapturingEmitter> created) {
        CapturingEmitter subscribe(UUID workspace, UUID account, String sessionId) {
            service.subscribe(workspace, account, sessionId);
            return created.get();
        }

        void shutdown() {
            service.shutdown();
        }
    }

    private static final class CapturingEmitter extends SseEmitter {
        private final StringBuilder text = new StringBuilder();
        volatile boolean completed;

        CapturingEmitter() {
            super(60_000L);
        }

        @Override
        public void send(SseEventBuilder builder) {
            synchronized (text) {
                builder.build().forEach(part -> text.append(part.getData()));
            }
        }

        @Override
        public synchronized void complete() {
            completed = true;
            super.complete();
        }

        String body() {
            synchronized (text) {
                return text.toString();
            }
        }

        List<Integer> counts() {
            return countsIn(body());
        }
    }

    private final class HttpStream {
        private final MvcResult result;
        private final CountDownLatch dispatched = new CountDownLatch(1);

        HttpStream(MvcResult result) {
            this.result = result;
            // MockMvc dispatches the async result when the emitter completes; listen before anything can close it
            ((MockAsyncContext) result.getRequest().getAsyncContext()).addDispatchHandler(dispatched::countDown);
        }

        String body() throws Exception {
            return result.getResponse().getContentAsString();
        }

        List<Integer> counts() throws Exception {
            return countsIn(body());
        }

        void awaitCompleted() throws Exception {
            assertThat(dispatched.await(BUDGET_MS, TimeUnit.MILLISECONDS))
                    .as("the stream is closed")
                    .isTrue();
        }
    }

    private static List<Integer> countsIn(String body) {
        var counts = new ArrayList<Integer>();
        Matcher matcher = COUNT.matcher(body);
        while (matcher.find()) {
            counts.add(Integer.parseInt(matcher.group(1)));
        }
        return counts;
    }

    private static int countOf(String body, String needle) {
        return body.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }

    private void awaitCounts(HttpStream stream, int events) throws Exception {
        awaitUntil(() -> stream.counts().size() >= events, BUDGET_MS);
    }

    private static void awaitCountsOf(CapturingEmitter emitter, int events) throws Exception {
        awaitUntil(() -> emitter.counts().size() >= events, BUDGET_MS);
    }

    private interface Condition {
        boolean holds() throws Exception;
    }

    private static void awaitUntil(Condition condition, long waitMs) throws Exception {
        long deadline = System.currentTimeMillis() + waitMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.holds()) {
                return;
            }
            Thread.sleep(25);
        }
        assertThat(condition.holds()).as("condition within %d ms", waitMs).isTrue();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext notificationStreamTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
            return new TenantContext() {
                @Override
                public Optional<UUID> currentWorkspaceId() {
                    try {
                        return Optional.of(scope.currentWorkspaceId());
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                }

                @Override
                public UUID requireWorkspaceId() {
                    return scope.currentWorkspaceId();
                }

                @Override
                public <T> T runIn(UUID workspaceId, Supplier<T> action) {
                    return scope.runIn(workspaceId, action);
                }

                @Override
                public void runIn(UUID workspaceId, Runnable action) {
                    scope.runIn(workspaceId, () -> {
                        action.run();
                        return null;
                    });
                }
            };
        }
    }
}
