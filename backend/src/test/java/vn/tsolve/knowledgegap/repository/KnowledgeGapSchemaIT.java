package vn.tsolve.knowledgegap.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(TwoTenantDatabases.class)
class KnowledgeGapSchemaIT {

    private static final Instant T1 = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-09T11:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-09T12:00:00Z");

    @Autowired
    private TenantScope workspace;

    @Autowired
    private TransactionTemplate tx;

    @Autowired
    private KnowledgeGapTopicRepository topics;

    @Autowired
    private KnowledgeGapSignalRepository signals;

    private final List<UUID> createdSignalsA = new ArrayList<>();
    private final List<UUID> createdTopicsA = new ArrayList<>();
    private final List<UUID> createdSignalsB = new ArrayList<>();
    private final List<UUID> createdTopicsB = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), createdSignalsA, createdTopicsA);
        cleanTenant(TwoTenantDatabases.tenantB(), createdSignalsB, createdTopicsB);
    }

    @Test
    void createsTablesInBothTenantDatabasesWithGuardPolicyAndNoAskerColumn_AC_001_9() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            List<String> topicColumns = db.queryForList(
                    "SELECT column_name FROM information_schema.columns"
                            + " WHERE table_schema = 'public' AND table_name = 'knowledge_gap_topic'",
                    String.class);
            assertThat(topicColumns)
                    .containsExactlyInAnyOrder(
                            "knowledge_gap_topic_id",
                            "department_id",
                            "title",
                            "centre",
                            "status",
                            "signal_count",
                            "last_signal_at",
                            "assignee_id",
                            "due_date",
                            "assigned_by",
                            "assigned_at",
                            "closed_at",
                            "closed_by",
                            "link_type",
                            "link_id",
                            "link_title",
                            "reopened_at",
                            "previous_link_type",
                            "previous_link_id",
                            "previous_link_title",
                            "created_at");

            List<String> signalColumns = db.queryForList(
                    "SELECT column_name FROM information_schema.columns"
                            + " WHERE table_schema = 'public' AND table_name = 'knowledge_gap_signal'",
                    String.class);
            assertThat(signalColumns)
                    .containsExactlyInAnyOrder(
                            "knowledge_gap_signal_id",
                            "kind",
                            "source_group",
                            "source_ref",
                            "department_id",
                            "project_id",
                            "text",
                            "vector",
                            "occurred_at",
                            "received_at",
                            "topic_id");

            for (String table : List.of("knowledge_gap_topic", "knowledge_gap_signal")) {
                Boolean rlsEnabled = db.queryForObject(
                        "SELECT c.relrowsecurity FROM pg_class c"
                                + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                                + " WHERE n.nspname = 'public' AND c.relname = ?",
                        Boolean.class,
                        table);
                assertThat(rlsEnabled).as("RLS enabled on %s", table).isTrue();

                List<Map<String, Object>> policies = db.queryForList(
                        "SELECT policyname, permissive, cmd FROM pg_policies"
                                + " WHERE schemaname = 'public' AND tablename = ?",
                        table);
                assertThat(policies)
                        .as("tenant_guard policy on %s", table)
                        .singleElement()
                        .satisfies(policy -> {
                            assertThat(policy.get("policyname")).isEqualTo("tenant_guard");
                            assertThat(policy.get("permissive")).isEqualTo("PERMISSIVE");
                            assertThat(policy.get("cmd")).isEqualTo("ALL");
                        });
            }
        }
    }

    @Test
    void generatesSourceGroupAndEnforcesUniqueSourcePerGroup_AC_001_5() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String ref = "ref-" + UUID.randomUUID();
        UUID webId = insertSignal(db, createdSignalsA, "CHATBOT_WEB", ref, null, null, "First question", T1, null);
        UUID issueId = insertSignal(db, createdSignalsA, "ISSUE", ref, null, null, "Issue summary", T2, null);

        assertThat(sourceGroup(db, webId)).isEqualTo("CHATBOT");
        assertThat(sourceGroup(db, issueId)).isEqualTo("ISSUE");

        // CHATBOT_JIRA_APP shares the CHATBOT source_group with CHATBOT_WEB, so the same source_ref is rejected.
        assertThatThrownBy(() -> insertSignal(
                        db, createdSignalsA, "CHATBOT_JIRA_APP", ref, null, null, "Duplicate chatbot", T2, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_knowledge_gap_signal_source");

        // A second ISSUE signal with the same issue key is rejected.
        assertThatThrownBy(
                        () -> insertSignal(db, createdSignalsA, "ISSUE", ref, null, null, "Duplicate issue", T3, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_knowledge_gap_signal_source");

        // A CHATBOT_JIRA_APP signal with its own source_ref succeeds and gets CHATBOT.
        String jiraRef = "jira-" + UUID.randomUUID();
        UUID jiraId =
                insertSignal(db, createdSignalsA, "CHATBOT_JIRA_APP", jiraRef, null, null, "Jira question", T3, null);
        assertThat(sourceGroup(db, jiraId)).isEqualTo("CHATBOT");
    }

    @Test
    void enforcesColumnChecksAnd1024DimensionVectors_AC_001_6() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String badVector = "[1.0,0.0,0.0]";
        String topicSql = """
                INSERT INTO knowledge_gap_topic (title, centre, status, signal_count, last_signal_at, created_at)
                VALUES (?, CAST(? AS vector), ?, ?, ?, ?)
                """;
        String signalSql = """
                INSERT INTO knowledge_gap_signal (kind, source_ref, text, vector, occurred_at, received_at)
                VALUES (?, ?, ?, CAST(? AS vector), ?, ?)
                """;

        assertThatThrownBy(() ->
                        db.update(topicSql, "Bad vector", badVector, "OPEN", 1, Timestamp.from(T1), Timestamp.from(T1)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> db.update(
                        topicSql, "Bad status", unitVector(), "INVALID", 1, Timestamp.from(T1), Timestamp.from(T1)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> db.update(
                        topicSql, "Zero count", unitVector(), "OPEN", 0, Timestamp.from(T1), Timestamp.from(T1)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> db.update(
                        signalSql,
                        "UNKNOWN",
                        "bad-" + UUID.randomUUID(),
                        "Text",
                        unitVector(),
                        Timestamp.from(T1),
                        Timestamp.from(T1)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> db.update(
                        signalSql,
                        "ISSUE",
                        "badvec-" + UUID.randomUUID(),
                        "Text",
                        badVector,
                        Timestamp.from(T1),
                        Timestamp.from(T1)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void mapsEntitiesAndTenantIsolation() {
        UUID departmentId = UUID.randomUUID();
        UUID assigneeA = UUID.randomUUID();
        UUID assigneeB = UUID.randomUUID();
        UUID assigner = UUID.randomUUID();
        UUID closer = UUID.randomUUID();
        UUID solutionId = UUID.randomUUID();
        LocalDate dueDate = LocalDate.of(2026, 12, 20);

        UUID topicIdA = insertTopic(TwoTenantDatabases.tenantA(), createdTopicsA, departmentId, "VPN setup", T1);
        UUID topicIdB = insertTopic(TwoTenantDatabases.tenantB(), createdTopicsB, departmentId, "Beta topic", T1);
        UUID olderSignal = insertSignal(
                TwoTenantDatabases.tenantA(),
                createdSignalsA,
                "CHATBOT_WEB",
                "ans-1-" + UUID.randomUUID(),
                departmentId,
                null,
                "Older question",
                T1,
                topicIdA);
        UUID newerSignal = insertSignal(
                TwoTenantDatabases.tenantA(),
                createdSignalsA,
                "ISSUE",
                "SUP-" + UUID.randomUUID(),
                departmentId,
                UUID.randomUUID(),
                "Newer issue",
                T2,
                topicIdA);

        // Tenant B cannot see Tenant A's topic.
        assertThat(inTenant(TwoTenantDatabases.BETA, () -> topics.findById(topicIdA)))
                .isEmpty();
        assertThat(inTenant(TwoTenantDatabases.BETA, () -> topics.findById(topicIdB)))
                .isPresent();

        // Exercise entity mapping and intention methods on KnowledgeGapTopic.
        inTenant(
                TwoTenantDatabases.ACME,
                () -> tx.execute(status -> {
                    KnowledgeGapTopic topic = topics.findById(topicIdA).orElseThrow();
                    assertThat(topic.getStatus()).isEqualTo(GapStatus.OPEN);
                    assertThat(topic.isReopened()).isFalse();
                    topic.assign(assigneeA, dueDate, assigner, T1);
                    topic.rename("VPN setup guide");
                    topic.moveAssignee(assigneeB, T2);
                    topic.close(GapLinkType.SOLUTION, solutionId, "VPN Solution", closer, T2);
                    return null;
                }));

        KnowledgeGapTopic closed = inTenant(
                TwoTenantDatabases.ACME, () -> topics.findById(topicIdA).orElseThrow());
        assertThat(closed.getTitle()).isEqualTo("VPN setup guide");
        assertThat(closed.getStatus()).isEqualTo(GapStatus.CLOSED);
        assertThat(closed.getAssigneeId()).isEqualTo(assigneeB);
        assertThat(closed.getDueDate()).isEqualTo(dueDate);
        assertThat(closed.getClosedBy()).isEqualTo(closer);
        assertThat(closed.getClosedAt()).isEqualTo(T2);
        assertThat(closed.getLinkType()).isEqualTo(GapLinkType.SOLUTION);
        assertThat(closed.getLinkId()).isEqualTo(solutionId);
        assertThat(closed.getLinkTitle()).isEqualTo("VPN Solution");

        inTenant(
                TwoTenantDatabases.ACME,
                () -> tx.execute(status -> {
                    KnowledgeGapTopic topic = topics.findById(topicIdA).orElseThrow();
                    topic.reopen(T3, true);
                    return null;
                }));

        KnowledgeGapTopic reopened = inTenant(
                TwoTenantDatabases.ACME, () -> topics.findById(topicIdA).orElseThrow());
        assertThat(reopened.getStatus()).isEqualTo(GapStatus.OPEN);
        assertThat(reopened.isReopened()).isTrue();
        assertThat(reopened.getReopenedAt()).isEqualTo(T3);
        assertThat(reopened.getLinkType()).isNull();
        assertThat(reopened.getLinkId()).isNull();
        assertThat(reopened.getLinkTitle()).isNull();
        assertThat(reopened.getClosedAt()).isNull();
        assertThat(reopened.getClosedBy()).isNull();
        assertThat(reopened.getPreviousLinkType()).isEqualTo(GapLinkType.SOLUTION);
        assertThat(reopened.getPreviousLinkId()).isEqualTo(solutionId);
        assertThat(reopened.getPreviousLinkTitle()).isEqualTo("VPN Solution");
        assertThat(reopened.getAssigneeId()).isEqualTo(assigneeB);
        assertThat(reopened.getDueDate()).isNull();

        KnowledgeGapSignal loadedOlder = inTenant(
                TwoTenantDatabases.ACME, () -> signals.findById(olderSignal).orElseThrow());
        assertThat(loadedOlder.getKind()).isEqualTo(GapSignalKind.CHATBOT_WEB);
        assertThat(loadedOlder.getTopicId()).isEqualTo(topicIdA);

        KnowledgeGapSignal loadedNewer = inTenant(
                TwoTenantDatabases.ACME, () -> signals.findById(newerSignal).orElseThrow());
        assertThat(loadedNewer.getKind()).isEqualTo(GapSignalKind.ISSUE);
        assertThat(loadedNewer.getTopicId()).isEqualTo(topicIdA);
    }

    @Test
    void findByIdForUpdateLocksTopicRowUntilCommit() {
        UUID topicId = insertTopic(TwoTenantDatabases.tenantA(), createdTopicsA, null, "Locked topic", T1);
        JdbcTemplate secondConnection = TwoTenantDatabases.tenantA();
        String lockSql = """
                SELECT knowledge_gap_topic_id FROM knowledge_gap_topic
                WHERE knowledge_gap_topic_id = ? FOR UPDATE NOWAIT
                """;

        inTenant(
                TwoTenantDatabases.ACME,
                () -> tx.execute(status -> {
                    assertThat(topics.findByIdForUpdate(topicId)).isPresent();
                    assertThatThrownBy(() -> secondConnection.queryForObject(lockSql, UUID.class, topicId))
                            .isInstanceOf(DataAccessException.class)
                            .satisfies(ex -> {
                                Throwable cause = ((DataAccessException) ex).getMostSpecificCause();
                                assertThat(cause).isInstanceOf(SQLException.class);
                                assertThat(((SQLException) cause).getSQLState()).isEqualTo("55P03");
                            });
                    return null;
                }));

        assertThat(secondConnection.queryForObject(lockSql, UUID.class, topicId))
                .isEqualTo(topicId);
    }

    private <T> T inTenant(UUID tenantId, Supplier<T> work) {
        return workspace.runIn(tenantId, work);
    }

    private static UUID insertTopic(
            JdbcTemplate db, List<UUID> tracker, UUID departmentId, String title, Instant createdAt) {
        String sql = """
                INSERT INTO knowledge_gap_topic (
                    department_id, title, centre, status, signal_count, last_signal_at, created_at)
                VALUES (?, ?, CAST(? AS vector), 'OPEN', 1, ?, ?)
                RETURNING knowledge_gap_topic_id
                """;
        Timestamp ts = Timestamp.from(createdAt);
        UUID id = db.queryForObject(sql, UUID.class, departmentId, title, unitVector(), ts, ts);
        tracker.add(id);
        return id;
    }

    private static UUID insertSignal(
            JdbcTemplate db,
            List<UUID> tracker,
            String kind,
            String sourceRef,
            UUID departmentId,
            UUID projectId,
            String text,
            Instant occurredAt,
            UUID topicId) {
        String sql = """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, project_id, text, vector, occurred_at, received_at, topic_id)
                VALUES (?, ?, ?, ?, ?, CAST(? AS vector), ?, ?, ?)
                RETURNING knowledge_gap_signal_id
                """;
        UUID id = db.queryForObject(
                sql,
                UUID.class,
                kind,
                sourceRef,
                departmentId,
                projectId,
                text,
                unitVector(),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
        tracker.add(id);
        return id;
    }

    private static String sourceGroup(JdbcTemplate db, UUID signalId) {
        return db.queryForObject(
                "SELECT source_group FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                String.class,
                signalId);
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
    }

    private static void cleanTenant(JdbcTemplate db, List<UUID> signalIds, List<UUID> topicIds) {
        for (UUID signalId : signalIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?", signalId);
        }
        signalIds.clear();
        for (UUID topicId : topicIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        topicIds.clear();
    }
}
