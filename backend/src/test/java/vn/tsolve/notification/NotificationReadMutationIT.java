package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.notification.dto.NotificationUnreadChanged;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173"
        })
@AutoConfigureMockMvc
@Import({TwoTenantDatabases.class, NotificationReadMutationIT.Fixtures.class})
class NotificationReadMutationIT {

    private static final String READ_ALL = "/api/v1/notifications/read-all";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantContext tenant;

    @Autowired
    private Fixtures.ChangeRecorder changes;

    @AfterEach
    void cleanOwnRows() {
        changes.clear();
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", me, other);
        }
    }

    @Test
    void AC_003_5_keepsFirstTimestampOnRepeatAndRace() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var id = insert(db, me, null);

        call(ACME, me, post(readUrl(id))).andExpect(status().isNoContent());
        var first = readAt(db, id);
        assertThat(first).isNotNull();
        call(ACME, me, post(readUrl(id))).andExpect(status().isNoContent());
        assertThat(readAt(db, id)).isEqualTo(first);

        var raced = insert(db, me, null);
        var pool = Executors.newFixedThreadPool(8);
        try {
            var calls = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 8; i++) {
                calls.add(pool.submit(() -> call(ACME, me, post(readUrl(raced)))
                        .andReturn()
                        .getResponse()
                        .getStatus()));
            }
            for (var call : calls) {
                assertThat(call.get()).isEqualTo(204);
            }
        } finally {
            pool.shutdownNow();
        }
        var stamp = readAt(db, raced);
        assertThat(stamp).isNotNull();
        call(ACME, me, post(readUrl(raced))).andExpect(status().isNoContent());
        assertThat(readAt(db, raced)).isEqualTo(stamp);
    }

    @Test
    void AC_002_8_reportsEachCommittedChangeOnceToTheRecipientWhoseCountChanged() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var a = insert(db, me, null);
        insert(db, me, null);
        insert(db, other, null);

        call(ACME, me, post(readUrl(a))).andExpect(status().isNoContent());
        assertThat(changes.recipients()).containsExactly(me);

        // a repeat, a foreign row and a missing row change no count, so nothing is reported
        call(ACME, me, post(readUrl(a))).andExpect(status().isNoContent());
        call(ACME, me, post(readUrl(insert(db, other, null)))).andExpect(status().isNotFound());
        assertThat(changes.recipients()).hasSize(1);

        call(ACME, me, post(READ_ALL)).andExpect(jsonPath("$.count").value(1));
        assertThat(changes.recipients()).containsExactly(me, me);
        call(ACME, me, post(READ_ALL)).andExpect(jsonPath("$.count").value(0));
        assertThat(changes.recipients()).hasSize(2);
        assertThat(changes.workspaces()).containsOnly(ACME);
    }

    @Test
    void AC_003_5_markOneRacingMarkAllReportsEveryChangeExactlyOnce() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 15; round++) {
                changes.clear();
                db.update("DELETE FROM notification WHERE recipient_account_id = ?", me);
                var ids = new ArrayList<String>();
                for (int i = 0; i < 5; i++) {
                    ids.add(insert(db, me, null));
                }
                var start = new CountDownLatch(1);
                var all = pool.submit(() -> {
                    start.await();
                    return JSON.readTree(call(ACME, me, post(READ_ALL))
                                    .andReturn()
                                    .getResponse()
                                    .getContentAsString())
                            .get("count")
                            .asInt();
                });
                var ones = pool.submit(() -> {
                    start.await();
                    for (var id : ids) {
                        call(ACME, me, post(readUrl(id))).andExpect(status().isNoContent());
                    }
                    return null;
                });
                start.countDown();
                int markedByAll = all.get();
                ones.get();

                assertThat(db.queryForObject(
                                "SELECT count(*) FROM notification WHERE recipient_account_id = ? AND read_at IS NULL",
                                Integer.class,
                                me))
                        .isZero();
                // each row changed once: by mark-all (counted in its response) or by a mark-one that reported it
                int reportedByOnes = 5 - markedByAll;
                int expectedEvents = (markedByAll > 0 ? 1 : 0) + reportedByOnes;
                assertThat(changes.recipients()).hasSize(expectedEvents).containsOnly(me);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void AC_003_6_updatesOwnUnreadAndReportsAffectedRows() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var alreadyRead = insert(db, me, Instant.parse("2026-12-01T10:00:00Z"));
        var a = insert(db, me, null);
        var b = insert(db, me, null);
        var foreign = insert(db, other, null);

        call(ACME, me, post(READ_ALL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        assertThat(readAt(db, a)).isNotNull();
        assertThat(readAt(db, b)).isNotNull();
        assertThat(readAt(db, alreadyRead)).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
        assertThat(readAt(db, foreign)).isNull();

        // nothing left to change: a no-op reports 0 and keeps the timestamps
        var stamp = readAt(db, a);
        call(ACME, me, post(READ_ALL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0));
        assertThat(readAt(db, a)).isEqualTo(stamp);
    }

    @Test
    void AC_003_7_hidesForeignAndMissingIds() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var foreign = insert(db, other, null);

        call(ACME, me, post(readUrl(foreign)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG04"));
        call(ACME, me, post(readUrl(UUID.randomUUID().toString())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        assertThat(readAt(db, foreign)).isNull();
    }

    @Test
    void AC_003_8_requiresSessionOnWrites() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var id = insert(db, me, null);

        call(ACME, null, post(readUrl(id)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        call(ACME, null, post(READ_ALL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
        assertThat(readAt(db, id)).isNull();
    }

    @Test
    void AC_007_1_scopesBothMutations() throws Exception {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        var mineAcme = insert(acme, me, null);
        var otherAcme = insert(acme, other, null);
        // the same Account UUID in another Workspace
        var mineBeta = insert(beta, me, null);

        call(ACME, me, post(readUrl(mineBeta))).andExpect(status().isNotFound());
        assertThat(readAt(beta, mineBeta)).isNull();

        call(ACME, me, post(READ_ALL)).andExpect(jsonPath("$.count").value(1));
        assertThat(readAt(acme, mineAcme)).isNotNull();
        assertThat(readAt(acme, otherAcme)).isNull();
        assertThat(readAt(beta, mineBeta)).isNull();

        call(BETA, me, post(readUrl(mineBeta))).andExpect(status().isNoContent());
        assertThat(readAt(beta, mineBeta)).isNotNull();
    }

    @Test
    void AC_007_5_returnsSameProblemForMissingAndForeign() throws Exception {
        var foreign = insert(TwoTenantDatabases.tenantA(), other, null);
        var inOtherWorkspace = insert(TwoTenantDatabases.tenantB(), me, null);

        // `instance` only echoes the path the caller sent; everything else must be identical
        var expected = problemWithoutInstance(readUrl(UUID.randomUUID().toString()));
        assertThat(expected.get("code").asText()).isEqualTo("MSG04");
        for (var id : List.of(foreign, inOtherWorkspace)) {
            assertThat(problemWithoutInstance(readUrl(id))).isEqualTo(expected);
        }
    }

    private com.fasterxml.jackson.databind.node.ObjectNode problemWithoutInstance(String url) throws Exception {
        var result = call(ACME, me, post(url)).andExpect(status().isNotFound());
        var problem = (com.fasterxml.jackson.databind.node.ObjectNode)
                JSON.readTree(result.andReturn().getResponse().getContentAsString());
        problem.remove("instance");
        return problem;
    }

    private static String readUrl(String id) {
        return "/api/v1/notifications/" + id + "/read";
    }

    private static Instant readAt(JdbcTemplate db, String id) {
        var stamp = db.queryForObject(
                "SELECT read_at FROM notification WHERE notification_id = ?::uuid", java.sql.Timestamp.class, id);
        return stamp == null ? null : stamp.toInstant();
    }

    private ResultActions call(UUID workspace, UUID account, MockHttpServletRequestBuilder request) {
        return tenant.runIn(workspace, () -> {
            try {
                request.with(csrf());
                if (account != null) {
                    var user = new TSolveUser(account, "u@example.test", "User", Set.of());
                    request.with(authentication(
                            UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities())));
                }
                return mvc.perform(request);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static String insert(JdbcTemplate db, UUID recipient, Instant readAt) {
        return db.queryForObject(
                """
                INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title, read_at)
                VALUES (?, 'SOLUTION_REJECTED', 'SOLUTION', ?, 'Target title', ?) RETURNING notification_id::text
                """,
                String.class,
                recipient,
                UUID.randomUUID().toString(),
                readAt == null ? null : java.sql.Timestamp.from(readAt));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        /** What the stream would be told: only changes that committed. */
        static class ChangeRecorder {
            private final List<NotificationUnreadChanged> seen = new CopyOnWriteArrayList<>();

            @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
            void on(NotificationUnreadChanged event) {
                seen.add(event);
            }

            void clear() {
                seen.clear();
            }

            List<UUID> recipients() {
                return seen.stream()
                        .flatMap(event -> event.recipientAccountIds().stream())
                        .toList();
            }

            List<UUID> workspaces() {
                return seen.stream().map(NotificationUnreadChanged::workspaceId).toList();
            }
        }

        @Bean
        ChangeRecorder changeRecorder() {
            return new ChangeRecorder();
        }

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext notificationMutationTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
