package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;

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
@Import({TwoTenantDatabases.class, KnowledgeGapTopicsIT.Fixtures.class})
class KnowledgeGapTopicsIT {

    private static final UUID DEPT_A = UUID.fromString("552f0000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("552f0000-0000-0000-0001-000000000002");
    private static final UUID DEPT_C = UUID.fromString("552f0000-0000-0000-0001-000000000003");
    private static final UUID DEPT_CLOSED_ONLY = UUID.fromString("552f0000-0000-0000-0001-000000000004");
    private static final UUID DEPT_UNKNOWN = UUID.fromString("552f0000-0000-0000-0001-000000000099");

    @Autowired
    private TenantContext tenant;

    @Autowired
    private KnowledgeGapTopics knowledgeGapTopics;

    @BeforeEach
    void seed() {
        cleanUp();
        SecurityContextHolder.clearContext();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        // ACME: DEPT_A = 2 OPEN (one reopened) + 1 CLOSED, DEPT_B = 1 OPEN, DEPT_CLOSED_ONLY = 1 CLOSED,
        // No Department = 2 OPEN + 1 CLOSED -> 5 OPEN total in ACME.
        insertTopic(acme, DEPT_A, "ACME Dept A open", "OPEN", null, now);
        insertTopic(acme, DEPT_A, "ACME Dept A reopened", "OPEN", now, now);
        insertTopic(acme, DEPT_A, "ACME Dept A closed", "CLOSED", null, now);
        insertTopic(acme, DEPT_B, "ACME Dept B open", "OPEN", null, now);
        insertTopic(acme, DEPT_CLOSED_ONLY, "ACME closed only", "CLOSED", null, now);
        insertTopic(acme, null, "ACME no dept open 1", "OPEN", null, now);
        insertTopic(acme, null, "ACME no dept open 2", "OPEN", null, now);
        insertTopic(acme, null, "ACME no dept closed", "CLOSED", null, now);
        // Ungrouped signal must never affect topic counts (AC-002.9).
        insertUngroupedSignal(acme, DEPT_A, "kgt-ungrouped-1", now);

        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        // BETA shares DEPT_A UUID to prove strict Workspace isolation:
        // DEPT_A = 1 OPEN + 1 CLOSED, DEPT_C = 2 OPEN, No Department = 1 OPEN -> 4 OPEN total in BETA.
        insertTopic(beta, DEPT_A, "BETA Dept A open", "OPEN", null, now);
        insertTopic(beta, DEPT_A, "BETA Dept A closed", "CLOSED", null, now);
        insertTopic(beta, DEPT_C, "BETA Dept C open 1", "OPEN", null, now);
        insertTopic(beta, DEPT_C, "BETA Dept C open 2", "OPEN", null, now);
        insertTopic(beta, null, "BETA no dept open", "OPEN", null, now);

        // Unrouted main DB row proves an unbound call throws rather than silently reading main().
        insertTopic(TwoTenantDatabases.main(), DEPT_A, "Main unrouted open", "OPEN", null, now);
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        for (JdbcTemplate db :
                List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB(), TwoTenantDatabases.main())) {
            db.update("DELETE FROM knowledge_gap_signal");
            db.update("DELETE FROM knowledge_gap_topic");
        }
    }

    @Test
    void countsOpenTopicsOfRequestedDepartmentsInBoundWorkspaceOnly_AC_009_1() {
        assertThat(countIn(ACME, Set.of(DEPT_A))).isEqualTo(2L);
        assertThat(countIn(ACME, Set.of(DEPT_B))).isEqualTo(1L);
        assertThat(countIn(ACME, Set.of(DEPT_A, DEPT_B))).isEqualTo(3L);
        assertThat(countIn(ACME, Set.of(DEPT_A, DEPT_CLOSED_ONLY, DEPT_UNKNOWN)))
                .isEqualTo(2L);
        assertThat(countIn(ACME, Set.of(DEPT_CLOSED_ONLY))).isZero();
        assertThat(countIn(ACME, Set.of(DEPT_UNKNOWN))).isZero();

        assertThat(countIn(BETA, Set.of(DEPT_A))).isEqualTo(1L);
        assertThat(countIn(BETA, Set.of(DEPT_C))).isEqualTo(2L);
        assertThat(countIn(BETA, Set.of(DEPT_A, DEPT_C))).isEqualTo(3L);
        assertThat(countIn(BETA, Set.of(DEPT_B))).isZero();
    }

    @Test
    void countsAllOpenTopicsIncludingNoDepartmentInBoundWorkspaceWhenDepartmentSetEmpty_Edge33_AC_009_2() {
        assertThat(countIn(ACME, Set.of())).isEqualTo(5L);
        assertThat(countIn(BETA, Set.of())).isEqualTo(4L);

        TwoTenantDatabases.tenantB().update("DELETE FROM knowledge_gap_topic");
        assertThat(countIn(BETA, Set.of())).isZero();
        assertThat(countIn(ACME, Set.of())).isEqualTo(5L);
    }

    @Test
    void rejectsNullDepartmentIdsAndUnboundWorkspaceWithoutCounting_Edge33_AC_009_3() {
        Set<UUID> withNull = Collections.singleton(null);
        Set<UUID> singleDept = Set.of(DEPT_A);

        assertThatThrownBy(() -> countIn(ACME, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> countIn(ACME, withNull)).isInstanceOf(IllegalArgumentException.class);

        assertThat(tenant.currentWorkspaceId()).isEmpty();
        assertThatThrownBy(() -> knowledgeGapTopics.openCount(Set.of())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> knowledgeGapTopics.openCount(singleDept)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void readsWithoutAuthenticationAndLeavesTablesUnchanged_AC_009_4() {
        SecurityContextHolder.clearContext();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        int acmeTopicsBefore = topicCount(acme);
        int acmeSignalsBefore = signalCount(acme);
        int betaTopicsBefore = topicCount(beta);

        assertThat(countIn(ACME, Set.of())).isEqualTo(5L);
        assertThat(countIn(ACME, Set.of(DEPT_A))).isEqualTo(2L);

        assertThat(topicCount(acme)).isEqualTo(acmeTopicsBefore);
        assertThat(signalCount(acme)).isEqualTo(acmeSignalsBefore);
        assertThat(topicCount(beta)).isEqualTo(betaTopicsBefore);
    }

    private long countIn(UUID workspaceId, Set<UUID> departmentIds) {
        return tenant.runIn(workspaceId, () -> knowledgeGapTopics.openCount(departmentIds));
    }

    private static int topicCount(JdbcTemplate db) {
        Integer count = db.queryForObject("SELECT count(*) FROM knowledge_gap_topic", Integer.class);
        return count == null ? 0 : count;
    }

    private static int signalCount(JdbcTemplate db) {
        Integer count = db.queryForObject("SELECT count(*) FROM knowledge_gap_signal", Integer.class);
        return count == null ? 0 : count;
    }

    private static void insertTopic(
            JdbcTemplate db, UUID departmentId, String title, String status, Instant reopenedAt, Instant now) {
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    department_id, title, centre, status, signal_count, last_signal_at, reopened_at, created_at)
                VALUES (?, ?, CAST(? AS vector), ?, 1, ?, ?, ?)
                """,
                departmentId,
                title,
                unitVector(),
                status,
                Timestamp.from(now),
                reopenedAt == null ? null : Timestamp.from(reopenedAt),
                Timestamp.from(now));
    }

    private static void insertUngroupedSignal(JdbcTemplate db, UUID departmentId, String sourceRef, Instant now) {
        db.update("""
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at, topic_id)
                VALUES ('CHATBOT_WEB', ?, ?, 'Ungrouped signal', CAST(? AS vector), ?, ?, NULL)
                """, sourceRef, departmentId, unitVector(), Timestamp.from(now), Timestamp.from(now));
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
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
        TenantContext knowledgeGapTopicsTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
