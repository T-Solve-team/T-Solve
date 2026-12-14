package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;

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
@Import({TwoTenantDatabases.class, NotificationReadApiIT.Fixtures.class})
class NotificationReadApiIT {

    private static final String LIST = "/api/v1/notifications";
    private static final String COUNT = "/api/v1/notifications/unread-count";

    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantContext tenant;

    @AfterEach
    void cleanOwnRows() {
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", me, other);
        }
    }

    @Test
    void AC_002_1_countsOnlyOwnUnread() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        insert(db, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(db, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(db, me, "SOLUTION_APPROVED", "SOLUTION", UUID.randomUUID().toString(), Instant.now(), Instant.now());
        insert(db, other, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());

        call(ACME, me, get(COUNT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));
        call(ACME, UUID.randomUUID(), get(COUNT)).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void AC_002_6_rejectsAnonymousWithMsg07() throws Exception {
        call(ACME, null, get(COUNT))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MSG07"));
    }

    @Test
    void AC_003_1_filtersAndPagesInStableOrder() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var tied = Instant.parse("2026-12-01T10:00:00Z");
        var ids = new ArrayList<String>();
        for (int i = 0; i < 3; i++) {
            ids.add(insert(
                    db, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, tied));
        }
        var newest = insert(
                db, me, "SOLUTION_APPROVED", "SOLUTION", UUID.randomUUID().toString(), null, tied.plusSeconds(60));
        var read = insert(
                db,
                me,
                "SOLUTION_APPROVED",
                "SOLUTION",
                UUID.randomUUID().toString(),
                tied.plusSeconds(90),
                tied.minusSeconds(60));
        var tiedDescending = new ArrayList<>(ids);
        tiedDescending.sort(Collections.reverseOrder());
        var expected = new ArrayList<String>();
        expected.add(newest);
        expected.addAll(tiedDescending);
        expected.add(read);

        var all = call(ACME, me, get(LIST)).andExpect(status().isOk());
        all.andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(5))
                .andExpect(jsonPath("$.page.totalPages").value(1));
        assertThat(ids(all)).containsExactlyElementsOf(expected);

        var unread = call(ACME, me, get(LIST).param("unread", "true"));
        unread.andExpect(jsonPath("$.page.totalElements").value(4));
        assertThat(ids(unread)).doesNotContain(read).startsWith(newest);

        var paged = new ArrayList<String>();
        for (int page = 0; page < 3; page++) {
            paged.addAll(ids(call(ACME, me, get(LIST).param("size", "2").param("page", String.valueOf(page)))));
        }
        assertThat(paged).containsExactlyElementsOf(ids(all));
        call(ACME, me, get(LIST).param("unread", "false"))
                .andExpect(jsonPath("$.page.totalElements").value(5));
        call(ACME, me, get(LIST).param("size", "100")).andExpect(status().isOk());
    }

    @Test
    void AC_003_2_returnsSnapshotAndMapsIssueSolutionKnowledgeGapAndBothProjectLinks() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        var solution = UUID.randomUUID().toString();
        var gap = UUID.randomUUID().toString();
        var project = UUID.randomUUID().toString();
        var base = Instant.parse("2026-12-01T10:00:00Z");
        insert(db, me, "ISSUE_HANDED_OVER", "ISSUE", "OPS-251", null, base.plusSeconds(1));
        insert(db, me, "SOLUTION_REJECTED", "SOLUTION", solution, null, base.plusSeconds(2));
        insert(db, me, "KNOWLEDGE_GAP_ASSIGNED", "KNOWLEDGE_GAP", gap, null, base.plusSeconds(3));
        insert(db, me, "PROJECT_HANDED_OVER", "PROJECT", project, null, base.plusSeconds(4));
        insert(db, me, "DEFAULT_RESOLVER_CLEARED", "PROJECT", project, null, base.plusSeconds(5));

        call(ACME, me, get(LIST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.content[0].type").value("DEFAULT_RESOLVER_CLEARED"))
                .andExpect(jsonPath("$.content[0].link").value("/jira-integration/projects/" + project))
                .andExpect(jsonPath("$.content[1].link").value("/review-queue"))
                .andExpect(jsonPath("$.content[2].targetType").value("KNOWLEDGE_GAP"))
                .andExpect(jsonPath("$.content[2].link").value("/knowledge-gaps/" + gap))
                .andExpect(jsonPath("$.content[3].link").value("/tickets/" + solution))
                .andExpect(jsonPath("$.content[3].targetId").value(solution))
                .andExpect(jsonPath("$.content[3].targetTitle").value("Target title"))
                .andExpect(jsonPath("$.content[3].text").value("Some reason"))
                .andExpect(jsonPath("$.content[3].readAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.content[3].id").exists())
                .andExpect(jsonPath("$.content[3].createdAt").exists())
                .andExpect(jsonPath("$.content[4].type").value("ISSUE_HANDED_OVER"))
                .andExpect(jsonPath("$.content[4].link").value("/issue-assist/OPS-251"));
    }

    @Test
    void AC_003_8_rejectsMalformedAndOutOfRangeAndAnonymous() throws Exception {
        for (var bad : List.of(
                new String[] {"unread", "maybe"},
                new String[] {"unread", "yes"},
                new String[] {"page", "-1"},
                new String[] {"page", "x"},
                new String[] {"size", "0"},
                new String[] {"size", "101"},
                new String[] {"size", "abc"})) {
            call(ACME, me, get(LIST).param(bad[0], bad[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MSG06"));
        }
        call(ACME, null, get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MSG07"));
    }

    @Test
    void AC_007_1_isolatesListAndCountAcrossAccountsAndWorkspaces() throws Exception {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        insert(acme, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(acme, other, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(acme, other, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        // the same Account UUID in another Workspace
        insert(beta, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(beta, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());
        insert(beta, me, "SOLUTION_REJECTED", "SOLUTION", UUID.randomUUID().toString(), null, Instant.now());

        call(ACME, me, get(COUNT)).andExpect(jsonPath("$.count").value(1));
        call(ACME, other, get(COUNT)).andExpect(jsonPath("$.count").value(2));
        call(BETA, me, get(COUNT)).andExpect(jsonPath("$.count").value(3));
        call(BETA, other, get(COUNT)).andExpect(jsonPath("$.count").value(0));
        call(ACME, me, get(LIST)).andExpect(jsonPath("$.page.totalElements").value(1));
        call(BETA, me, get(LIST)).andExpect(jsonPath("$.page.totalElements").value(3));
        call(BETA, other, get(LIST)).andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void R4_listAndCountP95StaysUnder200MsWithTenThousandRows() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        db.update("""
                INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title,
                                          created_at, read_at)
                SELECT ?, 'SOLUTION_REJECTED', 'SOLUTION', gen_random_uuid()::text, 'Target',
                       now() - (g || ' seconds')::interval, CASE WHEN g % 4 = 0 THEN now() END
                FROM generate_series(1, 10000) g
                """, me);
        db.execute("ANALYZE notification");
        var plan = db.queryForList("""
                EXPLAIN SELECT * FROM notification WHERE recipient_account_id = '%s' AND read_at IS NULL
                ORDER BY created_at DESC, notification_id DESC LIMIT 20
                """.formatted(me), String.class);
        System.out.println("R4 PLAN: " + plan);
        var samples = new ArrayList<Long>();
        for (int i = 0; i < 60; i++) {
            long start = System.nanoTime();
            call(ACME, me, get(LIST).param("unread", "true")).andExpect(status().isOk());
            call(ACME, me, get(COUNT)).andExpect(status().isOk());
            samples.add((System.nanoTime() - start) / 2_000_000);
        }
        Collections.sort(samples);
        long p95 = samples.get((int) Math.ceil(samples.size() * 0.95) - 1);
        System.out.println("R4 p95 ms (first 5 warm-up included, 60 pairs): " + p95);
        assertThat(p95).isLessThan(200);
    }

    private List<String> ids(ResultActions result) throws Exception {
        var body = result.andReturn().getResponse().getContentAsString();
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        var ids = new ArrayList<String>();
        json.get("content").forEach(node -> ids.add(node.get("id").asText()));
        return ids;
    }

    private ResultActions call(UUID workspace, UUID account, MockHttpServletRequestBuilder request) {
        return tenant.runIn(workspace, () -> {
            try {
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

    private static String insert(
            JdbcTemplate db,
            UUID recipient,
            String type,
            String targetType,
            String targetId,
            Instant readAt,
            Instant at) {
        return db.queryForObject(
                """
                INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title, target_key,
                                          text, created_at, read_at)
                VALUES (?, ?, ?, ?, 'Target title', ?, 'Some reason', ?, ?) RETURNING notification_id::text
                """,
                String.class,
                recipient,
                type,
                targetType,
                targetId,
                "ISSUE".equals(targetType) ? targetId : null,
                java.sql.Timestamp.from(at),
                readAt == null ? null : java.sql.Timestamp.from(readAt));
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
        TenantContext notificationReadTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
