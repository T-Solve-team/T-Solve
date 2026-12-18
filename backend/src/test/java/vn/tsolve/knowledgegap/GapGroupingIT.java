package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jobrunr.jobs.Job;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.jobs.states.FailedState;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.config.KnowledgeGapProperties;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.exception.KnowledgeGapGroupingException;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapGroupingService;
import vn.tsolve.knowledgegap.service.impl.GapGroupJobHandler;
import vn.tsolve.knowledgegap.service.impl.GapGroupingServiceImpl;
import vn.tsolve.knowledgegap.service.impl.GapJobQueue;
import vn.tsolve.knowledgegap.service.impl.GapTitle;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.WorkerJobsDatabase;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.config.WorkerConfiguration;
import vn.tsolve.worker.service.impl.CatalogWorkerTenantService;
import vn.tsolve.worker.support.FixedWorkspaceCatalog;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    TwoTenantDatabases.class,
    GapGroupingIT.WorkerBridgeConfig.class,
    GapGroupingServiceImpl.class,
    GapGroupJobHandler.class,
    GapJobQueue.class,
    WorkerConfiguration.class,
    CatalogWorkerTenantService.class
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GapGroupingIT {

    private static final PostgreSQLContainer<?> JOBS_DB = WorkerJobsDatabase.instance();
    private static final Instant T1 = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-09T11:00:00Z");

    @DynamicPropertySource
    static void workerProperties(DynamicPropertyRegistry registry) {
        registry.add("tsolve.worker.enabled", () -> "true");
        registry.add("jobrunr.background-job-server.enabled", () -> "true");
        registry.add("tsolve.worker.jdbc-url", JOBS_DB::getJdbcUrl);
        registry.add("tsolve.worker.username", JOBS_DB::getUsername);
        registry.add("tsolve.worker.password", JOBS_DB::getPassword);
    }

    @Autowired
    private TenantScope workspace;

    @Autowired
    private TenantContext tenantContext;

    @Autowired
    private TransactionTemplate tx;

    @Autowired
    private GapGroupingService groupingService;

    @Autowired
    private GapGroupJobHandler jobHandler;

    @Autowired
    private GapJobQueue jobQueue;

    @Autowired
    private JobRunrRuntime jobRunrRuntime;

    @Autowired
    private KnowledgeGapTopicRepository topicRepository;

    @BeforeEach
    void clearBefore() {
        cleanAllTenants();
    }

    @AfterEach
    void clearAfter() {
        cleanAllTenants();
    }

    @AfterAll
    void stopJobRunr() {
        jobRunrRuntime.stop();
    }

    @Test
    void comparesOnlySameDepartmentAndNoDepartmentAcrossOpenAndClosedTopics_Edge10_AC_002_1() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID deptA = UUID.randomUUID();
        UUID deptB = UUID.randomUUID();
        UUID deptC = UUID.randomUUID();

        UUID deptASignal = insertSignal(db, deptA, "Dept A VPN issue", vector(1, 0), T1);
        UUID deptBSignal = insertSignal(db, deptB, "Dept B VPN issue", vector(1, 0), T1);
        UUID noDeptSignal1 = insertSignal(db, null, "No dept VPN issue", vector(1, 0), T1);
        UUID noDeptSignal2 = insertSignal(db, null, "No dept VPN follow-up", vector(4, 3), T2);

        UUID closedTopicId = insertClosedTopic(db, deptC, "Closed VPN topic", vector(1, 0), T1);
        insertGroupedSignal(db, deptC, "Original closed signal", vector(1, 0), T1, closedTopicId);
        UUID deptCSignal = insertSignal(db, deptC, "Follow-up on closed topic", vector(4, 3), T2);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(deptASignal);
            jobHandler.execute(deptBSignal);
            jobHandler.execute(noDeptSignal1);
            jobHandler.execute(noDeptSignal2);
            jobHandler.execute(deptCSignal);
            return null;
        });

        UUID deptATopic = signalTopicId(db, deptASignal);
        UUID deptBTopic = signalTopicId(db, deptBSignal);
        UUID noDeptTopic1 = signalTopicId(db, noDeptSignal1);
        UUID noDeptTopic2 = signalTopicId(db, noDeptSignal2);
        UUID deptCTopic = signalTopicId(db, deptCSignal);

        assertThat(deptATopic).isNotNull().isNotEqualTo(deptBTopic).isNotEqualTo(noDeptTopic1);
        assertThat(deptBTopic).isNotNull().isNotEqualTo(noDeptTopic1);
        assertThat(noDeptTopic1).isNotNull().isEqualTo(noDeptTopic2);
        assertThat(deptCTopic).isEqualTo(closedTopicId);

        Map<String, Object> noDeptRow = topicRow(db, noDeptTopic1);
        assertThat(noDeptRow)
                .containsEntry("department_id", null)
                .containsEntry("signal_count", 2)
                .containsEntry("status", "OPEN");

        // Closed topic accepts the join (count, last_signal_at, centre) while staying CLOSED (reopen is Task 12).
        Map<String, Object> closedRow = topicRow(db, closedTopicId);
        assertThat(closedRow)
                .containsEntry("status", "CLOSED")
                .containsEntry("signal_count", 2)
                .containsEntry("last_signal_at", Timestamp.from(T2));
        assertThat(centreComponent(db, closedTopicId, 1)).isCloseTo(2.5f, within(1e-5f));
        assertThat(centreComponent(db, closedTopicId, 2)).isCloseTo(1.5f, within(1e-5f));
    }

    @Test
    void joinsAtExact08AndRejects06WhileUpdatingCountLastSignalAndMeanCentre_Edge9_Edge13_Edge40_AC_002_2() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID deptA = UUID.randomUUID();
        UUID deptB = UUID.randomUUID();
        UUID deptScale = UUID.randomUUID();

        // (1, 0, ...) · (4, 3, ...) = 4/5 = 0.8 (exact threshold -> joins); out-of-order occurredAt keeps GREATEST.
        UUID s1 = insertSignal(db, deptA, "First VPN signal", vector(1, 0), T2);
        UUID s2 = insertSignal(db, deptA, "Exact 0.8 earlier signal", vector(4, 3), T1);
        UUID s3 = insertSignal(db, deptA, "Later signal raising mean to (3, 2)", vector(4, 3), T3);

        // (1, 0, ...) · (3, 4, ...) = 3/5 = 0.6 (< 0.8 -> does not join).
        UUID b1 = insertSignal(db, deptB, "Base topic", vector(1, 0), T1);
        UUID b2 = insertSignal(db, deptB, "Similarity 0.6 signal", vector(3, 4), T2);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(s1);
            jobHandler.execute(s2);
            return null;
        });

        UUID topicA = signalTopicId(db, s1);
        assertThat(signalTopicId(db, s2)).isEqualTo(topicA);
        Map<String, Object> afterTwo = topicRow(db, topicA);
        assertThat(afterTwo).containsEntry("signal_count", 2).containsEntry("last_signal_at", Timestamp.from(T2));
        assertThat(centreComponent(db, topicA, 1)).isCloseTo(2.5f, within(1e-5f));
        assertThat(centreComponent(db, topicA, 2)).isCloseTo(1.5f, within(1e-5f));

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(s3);
            jobHandler.execute(b1);
            jobHandler.execute(b2);
            return null;
        });

        assertThat(signalTopicId(db, s3)).isEqualTo(topicA);
        Map<String, Object> afterThree = topicRow(db, topicA);
        assertThat(afterThree).containsEntry("signal_count", 3).containsEntry("last_signal_at", Timestamp.from(T3));
        assertThat(centreComponent(db, topicA, 1)).isCloseTo(3.0f, within(1e-5f));
        assertThat(centreComponent(db, topicA, 2)).isCloseTo(2.0f, within(1e-5f));
        assertThat(centreComponent(db, topicA, 3)).isCloseTo(0.0f, within(1e-5f));

        UUID topicB1 = signalTopicId(db, b1);
        UUID topicB2 = signalTopicId(db, b2);
        assertThat(topicB1).isNotNull().isNotEqualTo(topicB2);
        assertThat(topicRow(db, topicB1)).containsEntry("signal_count", 1);
        assertThat(topicRow(db, topicB2)).containsEntry("signal_count", 1);

        // Edge 13: SQL avg(vector) recomputes the exact mean across many grouped signals without loading vectors.
        UUID largeTopic = insertOpenTopic(db, UUID.randomUUID(), deptScale, "Large topic", vector(1, 0), 50, T1);
        for (int i = 0; i < 50; i++) {
            insertGroupedSignal(db, deptScale, "Signal " + i, vector(1, 0), T1.plusSeconds(i), largeTopic);
        }
        UUID extra = insertSignal(db, deptScale, "Signal 51", vector(52, 0), T3);
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(extra);
            return null;
        });
        assertThat(signalTopicId(db, extra)).isEqualTo(largeTopic);
        assertThat(topicRow(db, largeTopic)).containsEntry("signal_count", 51);
        assertThat(centreComponent(db, largeTopic, 1)).isCloseTo(2.0f, within(1e-5f));
    }

    @Test
    void createsNewOpenTopicWithTrimmedAndTruncatedTitleAndNoAssignee_Edge11_AC_002_3() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        String rawText = "   " + "Hướng dẫn VPN 🔒 cho nhân viên mới! ".repeat(8) + "   ";
        UUID signalId = insertSignal(db, dept, rawText, vector(4, 3), T2);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(signalId);
            return null;
        });

        UUID topicId = signalTopicId(db, signalId);
        assertThat(topicId).isNotNull();
        Map<String, Object> topic = topicRow(db, topicId);
        String expectedTitle = GapTitle.of(rawText);
        assertThat(topic)
                .containsEntry("department_id", dept)
                .containsEntry("title", expectedTitle)
                .containsEntry("status", "OPEN")
                .containsEntry("signal_count", 1)
                .containsEntry("last_signal_at", Timestamp.from(T2))
                .containsEntry("assignee_id", null)
                .containsEntry("due_date", null)
                .containsEntry("assigned_by", null)
                .containsEntry("assigned_at", null);
        assertThat(centreComponent(db, topicId, 1)).isCloseTo(4.0f, within(1e-5f));
        assertThat(centreComponent(db, topicId, 2)).isCloseTo(3.0f, within(1e-5f));
    }

    @Test
    void breaksEqualHighestSimilarityTieByEarliestCreatedTopic_Edge9_AC_002_4() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();

        // Give the earlier topic a lexicographically larger UUID so created_at (not id) must decide the tie.
        UUID earlierTopic = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
        UUID laterTopic = UUID.fromString("00000000-0000-4000-8000-000000000002");
        insertOpenTopic(db, earlierTopic, dept, "Created first", vector(4, 3), 1, T1);
        insertGroupedSignal(db, dept, "Earlier seed", vector(4, 3), T1, earlierTopic);
        insertOpenTopic(db, laterTopic, dept, "Created second", vector(4, -3), 1, T2);
        insertGroupedSignal(db, dept, "Later seed", vector(4, -3), T2, laterTopic);

        // Both (4, 3, ...) and (4, -3, ...) have exact cosine 4/5 = 0.8 with (1, 0, ...).
        UUID tiedSignal = insertSignal(db, dept, "Equidistant question", vector(1, 0), T3);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(tiedSignal);
            return null;
        });

        assertThat(signalTopicId(db, tiedSignal)).isEqualTo(earlierTopic);
        assertThat(topicRow(db, earlierTopic)).containsEntry("signal_count", 2);
        assertThat(topicRow(db, laterTopic)).containsEntry("signal_count", 1);
    }

    @Test
    void ignoresAlreadyGroupedAndMissingSignalsOnRedelivery_Edge8_AC_002_5() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        UUID signalId = insertSignal(db, dept, "Redelivered question", vector(1, 0), T1);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(signalId);
            jobHandler.execute(signalId);
            jobHandler.execute(UUID.randomUUID());
            return null;
        });

        UUID topicId = signalTopicId(db, signalId);
        assertThat(topicId).isNotNull();
        assertThat(topicRow(db, topicId)).containsEntry("signal_count", 1);
        Integer topicCount = db.queryForObject(
                "SELECT count(*) FROM knowledge_gap_topic WHERE department_id = ?", Integer.class, dept);
        assertThat(topicCount).isEqualTo(1);
    }

    @Test
    void serialisesConcurrentGroupingsInSameWorkspaceIntoOneTopic_Edge7_AC_002_7() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        UUID signal1 = insertSignal(db, dept, "Concurrent signal one", vector(1, 0), T1);
        UUID signal2 = insertSignal(db, dept, "Concurrent signal two", vector(4, 3), T2);

        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> workspace.runIn(TwoTenantDatabases.ACME, () -> {
                tx.executeWithoutResult(status -> {
                    groupingService.group(signal1);
                    lockHeld.countDown();
                    try {
                        assertThat(allowCommit.await(10, TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                });
                return null;
            }));

            assertThat(lockHeld.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> second = pool.submit(() -> workspace.runIn(TwoTenantDatabases.ACME, () -> {
                groupingService.group(signal2);
                return null;
            }));

            // Prove the second grouping is genuinely waiting on PostgreSQL's advisory lock before thread 1 commits.
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                Integer waiting = db.queryForObject(
                        "SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND NOT granted", Integer.class);
                assertThat(waiting).isGreaterThanOrEqualTo(1);
            });

            allowCommit.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            allowCommit.countDown();
            pool.shutdownNow();
        }

        List<UUID> topics = db.queryForList(
                "SELECT knowledge_gap_topic_id FROM knowledge_gap_topic WHERE department_id = ?", UUID.class, dept);
        assertThat(topics).hasSize(1);
        UUID onlyTopic = topics.getFirst();
        assertThat(topicRow(db, onlyTopic)).containsEntry("signal_count", 2);
        assertThat(signalTopicId(db, signal1)).isEqualTo(onlyTopic);
        assertThat(signalTopicId(db, signal2)).isEqualTo(onlyTopic);
    }

    @Test
    void neverCountsUngroupedSignalsInTopicCountOrCentre_AC_002_9() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        UUID grouped1 = insertSignal(db, dept, "Grouped one", vector(1, 0), T1);
        UUID ungrouped = insertSignal(db, dept, "Never grouped", vector(4, 3), T2);
        UUID grouped2 = insertSignal(db, dept, "Grouped two", vector(1, 0), T3);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(grouped1);
            jobHandler.execute(grouped2);
            return null;
        });

        UUID topicId = signalTopicId(db, grouped1);
        assertThat(signalTopicId(db, grouped2)).isEqualTo(topicId);
        assertThat(signalTopicId(db, ungrouped)).isNull();
        assertThat(topicRow(db, topicId)).containsEntry("signal_count", 2);
        assertThat(centreComponent(db, topicId, 1)).isCloseTo(1.0f, within(1e-5f));
        assertThat(centreComponent(db, topicId, 2)).isCloseTo(0.0f, within(1e-5f));
    }

    @Test
    void keepsStoredTitleWhenLaterSignalJoinsRenamedTopic_AC_007_4() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        UUID s1 = insertSignal(db, dept, "Original question starting the topic", vector(1, 0), T1);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(s1);
            return null;
        });

        UUID topicId = signalTopicId(db, s1);
        assertThat(topicId).isNotNull();
        assertThat(topicRow(db, topicId)).containsEntry("title", "Original question starting the topic");

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> {
                KnowledgeGapTopic topic =
                        topicRepository.findByIdForUpdate(topicId).orElseThrow();
                topic.rename("  Clear manually renamed title  ");
                topicRepository.save(topic);
            });
            return null;
        });
        assertThat(topicRow(db, topicId)).containsEntry("title", "Clear manually renamed title");

        UUID s2 = insertSignal(db, dept, "Later similar question with different wording", vector(4, 3), T2);
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(s2);
            return null;
        });

        assertThat(signalTopicId(db, s2)).isEqualTo(topicId);
        assertThat(topicRow(db, topicId))
                .containsEntry("title", "Clear manually renamed title")
                .containsEntry("signal_count", 2)
                .containsEntry("last_signal_at", Timestamp.from(T2));

        UUID closedDept = UUID.randomUUID();
        UUID closedTopicId = insertClosedTopic(db, closedDept, "Initial closed title", vector(1, 0), T1);
        insertGroupedSignal(db, closedDept, "Original closed signal", vector(1, 0), T1, closedTopicId);
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> {
                KnowledgeGapTopic topic =
                        topicRepository.findByIdForUpdate(closedTopicId).orElseThrow();
                topic.rename("Renamed closed topic");
                topicRepository.save(topic);
            });
            return null;
        });

        UUID s3 = insertSignal(db, closedDept, "Follow-up signal on renamed closed topic", vector(4, 3), T3);
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            jobHandler.execute(s3);
            return null;
        });

        assertThat(signalTopicId(db, s3)).isEqualTo(closedTopicId);
        assertThat(topicRow(db, closedTopicId))
                .containsEntry("title", "Renamed closed topic")
                .containsEntry("signal_count", 2)
                .containsEntry("last_signal_at", Timestamp.from(T3));
    }

    @Test
    void groupsSignalsInTwoWorkspacesThroughRealJobRunrWithTenantIsolation_Edge5_AC_002_1_AC_002_2_AC_002_3() {
        JdbcTemplate dbA = TwoTenantDatabases.tenantA();
        JdbcTemplate dbB = TwoTenantDatabases.tenantB();
        UUID sharedDept = UUID.randomUUID();

        UUID signalA1 = insertSignal(dbA, sharedDept, "ACME first signal", vector(1, 0), T1);
        UUID signalA2 = insertSignal(dbA, sharedDept, "ACME joining signal", vector(4, 3), T2);
        UUID signalB1 = insertSignal(dbB, sharedDept, "BETA isolated signal", vector(1, 0), T1);

        UUID jobA1 = tenantContext.runIn(TwoTenantDatabases.ACME, () -> jobQueue.enqueueGrouping(signalA1));
        UUID jobA2 = tenantContext.runIn(TwoTenantDatabases.ACME, () -> jobQueue.enqueueGrouping(signalA2));
        UUID jobB1 = tenantContext.runIn(TwoTenantDatabases.BETA, () -> jobQueue.enqueueGrouping(signalB1));

        await().atMost(Duration.ofSeconds(45)).untilAsserted(() -> {
            for (UUID jobId : List.of(jobA1, jobA2, jobB1)) {
                assertThat(jobState(jobId)).isEqualTo("SUCCEEDED");
            }
        });

        UUID topicA1 = signalTopicId(dbA, signalA1);
        UUID topicA2 = signalTopicId(dbA, signalA2);
        UUID topicB1 = signalTopicId(dbB, signalB1);

        assertThat(topicA1).isNotNull().isEqualTo(topicA2);
        assertThat(topicB1).isNotNull();
        assertThat(topicRow(dbA, topicA1)).containsEntry("signal_count", 2);
        assertThat(topicRow(dbB, topicB1)).containsEntry("signal_count", 1);
        assertThat(dbA.queryForObject("SELECT count(*) FROM knowledge_gap_topic", Integer.class))
                .isEqualTo(1);
        assertThat(dbB.queryForObject("SELECT count(*) FROM knowledge_gap_topic", Integer.class))
                .isEqualTo(1);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
    }

    @Test
    void rollsBackOnFailureRetriesThroughJobRunrAndRecordsOnlySanitisedFailureText_Edge6_Edge12_Edge39_AC_002_6() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID dept = UUID.randomUUID();
        String secretQuestion = "Secret payroll VPN question 987654";
        UUID signalId = insertSignal(db, dept, secretQuestion, vector(1, 0), T1);

        db.execute("""
                CREATE OR REPLACE FUNCTION fail_gap_grouping_with_text() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.topic_id IS NOT NULL AND NEW.knowledge_gap_signal_id = '%s'::uuid THEN
                        RAISE EXCEPTION 'Simulated DB failure quoting question: %%', NEW.text;
                    END IF;
                    RETURN NEW;
                END $$
                """.formatted(signalId));
        db.execute("""
                CREATE TRIGGER trg_fail_gap_grouping_with_text BEFORE UPDATE ON knowledge_gap_signal
                FOR EACH ROW EXECUTE FUNCTION fail_gap_grouping_with_text()
                """);

        try {
            UUID jobId = tenantContext.runIn(TwoTenantDatabases.ACME, () -> jobQueue.enqueueGrouping(signalId));

            // Wait for the first attempt to fail after the topic insert, roll back, and record a FAILED state.
            await().atMost(Duration.ofSeconds(45)).untilAsserted(() -> {
                String json = jobJson(jobId);
                Job job = new JobMapper(new JacksonJsonMapper()).deserializeJob(json);
                Optional<FailedState> failedState = job.getJobStates().stream()
                        .filter(FailedState.class::isInstance)
                        .map(FailedState.class::cast)
                        .findFirst();
                assertThat(failedState).isPresent();
            });

            // Edge 12 & AC-002.6: the topic insert before the failing signal update was rolled back cleanly.
            assertThat(signalTopicId(db, signalId)).isNull();
            Integer topicsAfterFailure = db.queryForObject(
                    "SELECT count(*) FROM knowledge_gap_topic WHERE department_id = ?", Integer.class, dept);
            assertThat(topicsAfterFailure).isZero();

            // Edge 39: JobRunr's stored failure text (message, stack trace and raw JSON) holds only id & class.
            String rawJson = jobJson(jobId);
            Job failedJob = new JobMapper(new JacksonJsonMapper()).deserializeJob(rawJson);
            FailedState failed = failedJob.getJobStates().stream()
                    .filter(FailedState.class::isInstance)
                    .map(FailedState.class::cast)
                    .findFirst()
                    .orElseThrow();

            assertThat(failed.getExceptionType()).isEqualTo(KnowledgeGapGroupingException.class.getName());
            assertThat(failed.getExceptionMessage())
                    .startsWith("Knowledge gap grouping failed for signal " + signalId + " (")
                    .endsWith(")")
                    .doesNotContain(secretQuestion)
                    .doesNotContain("Simulated DB failure");
            assertThat(failed.getStackTrace()).doesNotContain(secretQuestion).doesNotContain("Simulated DB failure");
            assertThat(rawJson)
                    .contains(signalId.toString())
                    .doesNotContain(secretQuestion)
                    .doesNotContain("Simulated DB failure");

            // Drop the trigger so JobRunr's automatic retry succeeds.
            db.execute("DROP TRIGGER IF EXISTS trg_fail_gap_grouping_with_text ON knowledge_gap_signal");
            db.execute("DROP FUNCTION IF EXISTS fail_gap_grouping_with_text()");

            await().atMost(Duration.ofSeconds(75))
                    .untilAsserted(() -> assertThat(jobState(jobId)).isEqualTo("SUCCEEDED"));

            UUID topicId = signalTopicId(db, signalId);
            assertThat(topicId).isNotNull();
            assertThat(topicRow(db, topicId))
                    .containsEntry("status", "OPEN")
                    .containsEntry("signal_count", 1)
                    .containsEntry("title", secretQuestion);
        } finally {
            db.execute("DROP TRIGGER IF EXISTS trg_fail_gap_grouping_with_text ON knowledge_gap_signal");
            db.execute("DROP FUNCTION IF EXISTS fail_gap_grouping_with_text()");
        }
    }

    private static void cleanAllTenants() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM knowledge_gap_signal");
            db.update("DELETE FROM knowledge_gap_topic");
        }
    }

    private static UUID insertSignal(
            JdbcTemplate db, UUID departmentId, String text, float[] vector, Instant occurredAt) {
        return db.queryForObject(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, project_id, text, vector, occurred_at, received_at)
                VALUES ('CHATBOT_WEB', ?, ?, NULL, ?, CAST(? AS vector), ?, ?)
                RETURNING knowledge_gap_signal_id
                """,
                UUID.class,
                "ref-" + UUID.randomUUID(),
                departmentId,
                text,
                GapVectors.literal(vector),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt));
    }

    private static void insertGroupedSignal(
            JdbcTemplate db, UUID departmentId, String text, float[] vector, Instant occurredAt, UUID topicId) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, project_id, text, vector, occurred_at, received_at, topic_id)
                VALUES ('CHATBOT_WEB', ?, ?, NULL, ?, CAST(? AS vector), ?, ?, ?)
                """,
                "ref-" + UUID.randomUUID(),
                departmentId,
                text,
                GapVectors.literal(vector),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
    }

    private static UUID insertOpenTopic(
            JdbcTemplate db,
            UUID topicId,
            UUID departmentId,
            String title,
            float[] centre,
            int signalCount,
            Instant createdAt) {
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'OPEN', ?, ?, ?)
                """,
                topicId,
                departmentId,
                title,
                GapVectors.literal(centre),
                signalCount,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        return topicId;
    }

    private static UUID insertClosedTopic(
            JdbcTemplate db, UUID departmentId, String title, float[] centre, Instant createdAt) {
        UUID topicId = UUID.randomUUID();
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status, signal_count, last_signal_at,
                    closed_at, closed_by, link_type, link_id, link_title, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'CLOSED', 1, ?, ?, ?, 'SOLUTION', ?, 'VPN guide', ?)
                """,
                topicId,
                departmentId,
                title,
                GapVectors.literal(centre),
                Timestamp.from(createdAt),
                Timestamp.from(createdAt),
                UUID.randomUUID(),
                UUID.randomUUID(),
                Timestamp.from(createdAt));
        return topicId;
    }

    private static UUID signalTopicId(JdbcTemplate db, UUID signalId) {
        return db.queryForObject(
                "SELECT topic_id FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?", UUID.class, signalId);
    }

    private static Map<String, Object> topicRow(JdbcTemplate db, UUID topicId) {
        return db.queryForMap("SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
    }

    private static float centreComponent(JdbcTemplate db, UUID topicId, int oneBasedIndex) {
        Float value = db.queryForObject(
                "SELECT (centre::real[])[" + oneBasedIndex
                        + "] FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                Float.class,
                topicId);
        return value == null ? Float.NaN : value;
    }

    private static float[] vector(float x, float y) {
        float[] values = new float[GapVectors.DIMENSIONS];
        values[0] = x;
        values[1] = y;
        return values;
    }

    private static JdbcTemplate jobsJdbc() {
        return new JdbcTemplate(
                new DriverManagerDataSource(JOBS_DB.getJdbcUrl(), JOBS_DB.getUsername(), JOBS_DB.getPassword()));
    }

    private static String jobState(UUID jobId) {
        return jobsJdbc()
                .queryForObject("SELECT state FROM jobrunr_jobs WHERE id::text = ?", String.class, jobId.toString());
    }

    private static String jobJson(UUID jobId) {
        return jobsJdbc()
                .queryForObject(
                        "SELECT jobasjson FROM jobrunr_jobs WHERE id::text = ?", String.class, jobId.toString());
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(KnowledgeGapProperties.class)
    static class WorkerBridgeConfig {

        @Bean
        TenantContext tenantContext(TenantScope scope) {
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

        @Bean
        WorkspaceCatalog workspaceCatalog() {
            return new FixedWorkspaceCatalog(Map.of(
                    TwoTenantDatabases.ACME, WorkspaceStatus.ACTIVE, TwoTenantDatabases.BETA, WorkspaceStatus.ACTIVE));
        }
    }
}
