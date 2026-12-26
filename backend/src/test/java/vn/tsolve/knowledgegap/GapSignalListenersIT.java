package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.impl.ChatbotGapListener;
import vn.tsolve.knowledgegap.service.impl.GapJobQueue;
import vn.tsolve.knowledgegap.service.impl.GapSignalServiceImpl;
import vn.tsolve.knowledgegap.service.impl.TriageGapListener;
import vn.tsolve.triage.event.TriageKnowledgeGapEvent;
import vn.tsolve.worker.service.TenantJobService;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    TwoTenantDatabases.class,
    GapSignalListenersIT.ListenersTestConfig.class,
    GapJobQueue.class,
    GapSignalServiceImpl.class,
    ChatbotGapListener.class,
    TriageGapListener.class
})
class GapSignalListenersIT {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-09T12:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T12:00:05Z");
    private static final String SELECT_SIGNAL_SQL = """
            SELECT knowledge_gap_signal_id, kind, source_group, source_ref, department_id, project_id,
                   text, occurred_at, topic_id, vector_dims(vector) AS vector_dims
            FROM knowledge_gap_signal
            WHERE source_group = ? AND source_ref = ?
            """;

    @Autowired
    private TenantScope workspace;

    @Autowired
    private TransactionTemplate tx;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TenantJobService workerJobs;

    private final List<String> createdSourceRefsA = new ArrayList<>();
    private final List<String> createdSourceRefsB = new ArrayList<>();

    @BeforeEach
    void setUp() {
        reset(workerJobs);
        when(workerJobs.enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any()))
                .thenReturn(UUID.randomUUID());
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), createdSourceRefsA);
        cleanTenant(TwoTenantDatabases.tenantB(), createdSourceRefsB);
    }

    @Test
    void storesChatbotWebAndJiraAppSignalsAndQueuesGroupingAfterCommit_AC_001_1_AC_001_3() {
        UUID webAnswerId = UUID.randomUUID();
        UUID jiraAnswerId = UUID.randomUUID();
        UUID firstDepartment = UUID.randomUUID();
        UUID secondDepartment = UUID.randomUUID();
        UUID jiraProjectId = UUID.randomUUID();
        Instant jiraOccurredAt = OCCURRED_AT.plusSeconds(30);
        createdSourceRefsA.add(webAnswerId.toString());
        createdSourceRefsA.add(jiraAnswerId.toString());

        List<UUID> queuedSignals = new ArrayList<>();
        doAnswer(call -> {
                    UUID signalId = call.getArgument(1);
                    // A separate connection sees the row only after the signal's REQUIRES_NEW transaction committed.
                    Integer count = TwoTenantDatabases.tenantA()
                            .queryForObject(
                                    "SELECT count(*) FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                                    Integer.class,
                                    signalId);
                    assertThat(count).isEqualTo(1);
                    queuedSignals.add(signalId);
                    return UUID.randomUUID();
                })
                .when(workerJobs)
                .enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        ChatbotKnowledgeGapEvent webEvent = new ChatbotKnowledgeGapEvent(
                webAnswerId,
                "How do I enable MFA for Jira?",
                unitVector(),
                List.of(firstDepartment, secondDepartment),
                null,
                ChatbotKnowledgeGapEvent.Source.WEB,
                OCCURRED_AT);
        ChatbotKnowledgeGapEvent jiraEvent = new ChatbotKnowledgeGapEvent(
                jiraAnswerId,
                "Where is the Q4 release checklist?",
                unitVector(),
                List.of(),
                jiraProjectId,
                ChatbotKnowledgeGapEvent.Source.JIRA_APP,
                jiraOccurredAt);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> events.publishEvent(webEvent));
            return null;
        });
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> events.publishEvent(jiraEvent));
            return null;
        });

        Map<String, Object> webRow =
                TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "CHATBOT", webAnswerId.toString());
        UUID webSignalId = (UUID) webRow.get("knowledge_gap_signal_id");
        assertThat(webRow)
                .containsEntry("kind", "CHATBOT_WEB")
                .containsEntry("source_group", "CHATBOT")
                .containsEntry("source_ref", webAnswerId.toString())
                .containsEntry("department_id", firstDepartment)
                .containsEntry("project_id", null)
                .containsEntry("text", "How do I enable MFA for Jira?")
                .containsEntry("topic_id", null);
        assertThat(((Timestamp) webRow.get("occurred_at")).toInstant()).isEqualTo(OCCURRED_AT);
        assertThat(((Number) webRow.get("vector_dims")).intValue()).isEqualTo(GapVectors.DIMENSIONS);

        Map<String, Object> jiraRow =
                TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "CHATBOT", jiraAnswerId.toString());
        UUID jiraSignalId = (UUID) jiraRow.get("knowledge_gap_signal_id");
        assertThat(jiraRow)
                .containsEntry("kind", "CHATBOT_JIRA_APP")
                .containsEntry("source_group", "CHATBOT")
                .containsEntry("source_ref", jiraAnswerId.toString())
                .containsEntry("department_id", null)
                .containsEntry("project_id", jiraProjectId)
                .containsEntry("text", "Where is the Q4 release checklist?")
                .containsEntry("topic_id", null);
        assertThat(((Timestamp) jiraRow.get("occurred_at")).toInstant()).isEqualTo(jiraOccurredAt);
        assertThat(((Number) jiraRow.get("vector_dims")).intValue()).isEqualTo(GapVectors.DIMENSIONS);

        assertThat(queuedSignals).containsExactly(webSignalId, jiraSignalId);
        verify(workerJobs, times(2)).enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), webAnswerId.toString()))
                .isZero();
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), jiraAnswerId.toString()))
                .isZero();
    }

    @Test
    void storesTriageSignalAndQueuesGroupingAfterCommit_AC_001_2_AC_001_3() {
        String issueKey = "SUP-" + UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID departmentId = UUID.randomUUID();
        createdSourceRefsA.add(issueKey);

        List<UUID> queuedSignals = new ArrayList<>();
        doAnswer(call -> {
                    UUID signalId = call.getArgument(1);
                    Integer count = TwoTenantDatabases.tenantA()
                            .queryForObject(
                                    "SELECT count(*) FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                                    Integer.class,
                                    signalId);
                    assertThat(count).isEqualTo(1);
                    queuedSignals.add(signalId);
                    return UUID.randomUUID();
                })
                .when(workerJobs)
                .enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        TriageKnowledgeGapEvent event = new TriageKnowledgeGapEvent(
                issueKey,
                projectId,
                List.of(departmentId),
                "VPN client fails with error 809 on Windows",
                unitVector(),
                OCCURRED_AT);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> events.publishEvent(event));
            return null;
        });

        Map<String, Object> row = TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "ISSUE", issueKey);
        UUID signalId = (UUID) row.get("knowledge_gap_signal_id");
        assertThat(row)
                .containsEntry("kind", "ISSUE")
                .containsEntry("source_group", "ISSUE")
                .containsEntry("source_ref", issueKey)
                .containsEntry("department_id", departmentId)
                .containsEntry("project_id", projectId)
                .containsEntry("text", "VPN client fails with error 809 on Windows")
                .containsEntry("topic_id", null);
        assertThat(((Timestamp) row.get("occurred_at")).toInstant()).isEqualTo(OCCURRED_AT);
        assertThat(((Number) row.get("vector_dims")).intValue()).isEqualTo(GapVectors.DIMENSIONS);

        assertThat(queuedSignals).containsExactly(signalId);
        verify(workerJobs, times(1)).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, signalId);
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), issueKey)).isZero();
    }

    @Test
    void rollsBackPublisherAndStoresIssueOnRetry_AC_001_10_BUG_516() {
        String issueKey = "RETRY-" + UUID.randomUUID();
        String publisherRef = "PUBLISHER-" + UUID.randomUUID();
        createdSourceRefsA.add(issueKey);
        createdSourceRefsA.add(publisherRef);
        TriageKnowledgeGapEvent event = new TriageKnowledgeGapEvent(
                issueKey, UUID.randomUUID(), List.of(), "VPN connection failed", unitVector(), OCCURRED_AT);
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        Runnable publish = () -> {
            jdbc.update("""
                    INSERT INTO knowledge_gap_signal (kind, source_ref, text, vector, occurred_at, received_at)
                    VALUES ('ISSUE', ?, 'Publisher write', CAST(? AS vector), now(), now())
                    """, publisherRef, GapVectors.literal(unitVector()));
            events.publishEvent(event);
        };

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                        publish.run();
                        // Hide the table from the before-commit listener for this transaction only.
                        jdbc.execute("SET LOCAL search_path TO pg_catalog");
                    }))
                    .isInstanceOf(DataAccessException.class);
            assertThat(countBySourceRef(db, publisherRef)).isZero();
            assertThat(countBySourceRef(db, issueKey)).isZero();
            verifyNoInteractions(workerJobs);

            tx.executeWithoutResult(status -> publish.run());
            return null;
        });

        assertThat(countBySourceRef(db, publisherRef)).isEqualTo(1);
        Map<String, Object> row = db.queryForMap(SELECT_SIGNAL_SQL, "ISSUE", issueKey);
        verify(workerJobs).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, (UUID) row.get("knowledge_gap_signal_id"));
    }

    @Test
    void storesNoSignalAndQueuesNoJobWhenPublisherTransactionRollsBack_Edge4_AC_001_8() {
        UUID chatbotAcmeId = UUID.randomUUID();
        UUID chatbotBetaId = UUID.randomUUID();
        String triageAcmeKey = "RB-A-" + UUID.randomUUID();
        String triageBetaKey = "RB-B-" + UUID.randomUUID();
        createdSourceRefsA.add(chatbotAcmeId.toString());
        createdSourceRefsA.add(triageAcmeKey);
        createdSourceRefsB.add(chatbotBetaId.toString());
        createdSourceRefsB.add(triageBetaKey);

        ChatbotKnowledgeGapEvent chatbotAcme = new ChatbotKnowledgeGapEvent(
                chatbotAcmeId,
                "Rolled back ACME question",
                unitVector(),
                List.of(),
                null,
                ChatbotKnowledgeGapEvent.Source.WEB,
                OCCURRED_AT);
        TriageKnowledgeGapEvent triageAcme = new TriageKnowledgeGapEvent(
                triageAcmeKey, UUID.randomUUID(), List.of(), "Rolled back ACME issue", unitVector(), OCCURRED_AT);
        ChatbotKnowledgeGapEvent chatbotBeta = new ChatbotKnowledgeGapEvent(
                chatbotBetaId,
                "Rolled back BETA question",
                unitVector(),
                List.of(),
                UUID.randomUUID(),
                ChatbotKnowledgeGapEvent.Source.JIRA_APP,
                OCCURRED_AT);
        TriageKnowledgeGapEvent triageBeta = new TriageKnowledgeGapEvent(
                triageBetaKey, UUID.randomUUID(), List.of(), "Rolled back BETA issue", unitVector(), OCCURRED_AT);

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> {
                events.publishEvent(chatbotAcme);
                status.setRollbackOnly();
            });
            return null;
        });
        assertThatThrownBy(() -> workspace.runIn(TwoTenantDatabases.ACME, () -> {
                    tx.executeWithoutResult(status -> {
                        events.publishEvent(triageAcme);
                        throw new IllegalStateException("publisher failure in ACME");
                    });
                    return null;
                }))
                .isInstanceOf(IllegalStateException.class);

        workspace.runIn(TwoTenantDatabases.BETA, () -> {
            tx.executeWithoutResult(status -> {
                events.publishEvent(chatbotBeta);
                status.setRollbackOnly();
            });
            return null;
        });
        assertThatThrownBy(() -> workspace.runIn(TwoTenantDatabases.BETA, () -> {
                    tx.executeWithoutResult(status -> {
                        events.publishEvent(triageBeta);
                        throw new IllegalStateException("publisher failure in BETA");
                    });
                    return null;
                }))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(workerJobs);
        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), chatbotAcmeId.toString()))
                .isZero();
        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), triageAcmeKey))
                .isZero();
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), chatbotBetaId.toString()))
                .isZero();
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), triageBetaKey))
                .isZero();
    }

    @Test
    void isolatesChatbotAndTriageSignalsAcrossTwoWorkspaces_Edge5_AC_001_1_AC_001_2() {
        UUID sharedAnswerId = UUID.randomUUID();
        String sharedIssueKey = "ISO-" + UUID.randomUUID();
        UUID acmeOnlyAnswerId = UUID.randomUUID();
        String betaOnlyIssueKey = "BETA-" + UUID.randomUUID();
        createdSourceRefsA.add(sharedAnswerId.toString());
        createdSourceRefsA.add(sharedIssueKey);
        createdSourceRefsA.add(acmeOnlyAnswerId.toString());
        createdSourceRefsB.add(sharedAnswerId.toString());
        createdSourceRefsB.add(sharedIssueKey);
        createdSourceRefsB.add(betaOnlyIssueKey);

        List<UUID> queuedWorkspaces = new ArrayList<>();
        doAnswer(call -> {
                    queuedWorkspaces.add(workspace.currentWorkspaceId());
                    return UUID.randomUUID();
                })
                .when(workerJobs)
                .enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> {
                events.publishEvent(new ChatbotKnowledgeGapEvent(
                        sharedAnswerId,
                        "ACME chatbot question",
                        unitVector(),
                        List.of(),
                        null,
                        ChatbotKnowledgeGapEvent.Source.WEB,
                        OCCURRED_AT));
                events.publishEvent(new TriageKnowledgeGapEvent(
                        sharedIssueKey,
                        UUID.randomUUID(),
                        List.of(),
                        "ACME triage summary",
                        unitVector(),
                        OCCURRED_AT));
                events.publishEvent(new ChatbotKnowledgeGapEvent(
                        acmeOnlyAnswerId,
                        "ACME only question",
                        unitVector(),
                        List.of(),
                        null,
                        ChatbotKnowledgeGapEvent.Source.WEB,
                        OCCURRED_AT));
            });
            return null;
        });

        workspace.runIn(TwoTenantDatabases.BETA, () -> {
            tx.executeWithoutResult(status -> {
                events.publishEvent(new ChatbotKnowledgeGapEvent(
                        sharedAnswerId,
                        "BETA chatbot question",
                        unitVector(),
                        List.of(),
                        UUID.randomUUID(),
                        ChatbotKnowledgeGapEvent.Source.JIRA_APP,
                        OCCURRED_AT));
                events.publishEvent(new TriageKnowledgeGapEvent(
                        sharedIssueKey,
                        UUID.randomUUID(),
                        List.of(),
                        "BETA triage summary",
                        unitVector(),
                        OCCURRED_AT));
                events.publishEvent(new TriageKnowledgeGapEvent(
                        betaOnlyIssueKey,
                        UUID.randomUUID(),
                        List.of(),
                        "BETA only summary",
                        unitVector(),
                        OCCURRED_AT));
            });
            return null;
        });

        assertThat(TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "CHATBOT", sharedAnswerId.toString()))
                .containsEntry("kind", "CHATBOT_WEB")
                .containsEntry("text", "ACME chatbot question");
        assertThat(TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "ISSUE", sharedIssueKey))
                .containsEntry("text", "ACME triage summary");
        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), acmeOnlyAnswerId.toString()))
                .isEqualTo(1);
        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), betaOnlyIssueKey))
                .isZero();

        assertThat(TwoTenantDatabases.tenantB().queryForMap(SELECT_SIGNAL_SQL, "CHATBOT", sharedAnswerId.toString()))
                .containsEntry("kind", "CHATBOT_JIRA_APP")
                .containsEntry("text", "BETA chatbot question");
        assertThat(TwoTenantDatabases.tenantB().queryForMap(SELECT_SIGNAL_SQL, "ISSUE", sharedIssueKey))
                .containsEntry("text", "BETA triage summary");
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), betaOnlyIssueKey))
                .isEqualTo(1);
        assertThat(countBySourceRef(TwoTenantDatabases.tenantB(), acmeOnlyAnswerId.toString()))
                .isZero();

        assertThat(queuedWorkspaces)
                .containsExactly(
                        TwoTenantDatabases.ACME,
                        TwoTenantDatabases.ACME,
                        TwoTenantDatabases.ACME,
                        TwoTenantDatabases.BETA,
                        TwoTenantDatabases.BETA,
                        TwoTenantDatabases.BETA);
    }

    @Test
    void ignoresReplayedChatbotAndTriageEventsAndQueuesOnlyOnce_Edge1_AC_001_5() {
        UUID answerId = UUID.randomUUID();
        String issueKey = "DUP-" + UUID.randomUUID();
        createdSourceRefsA.add(answerId.toString());
        createdSourceRefsA.add(issueKey);

        ChatbotKnowledgeGapEvent firstChatbot = new ChatbotKnowledgeGapEvent(
                answerId,
                "Original chatbot question",
                unitVector(),
                List.of(),
                null,
                ChatbotKnowledgeGapEvent.Source.WEB,
                OCCURRED_AT);
        ChatbotKnowledgeGapEvent replayedChatbot = new ChatbotKnowledgeGapEvent(
                answerId,
                "Replayed chatbot question",
                unitVector(),
                List.of(),
                UUID.randomUUID(),
                ChatbotKnowledgeGapEvent.Source.JIRA_APP,
                OCCURRED_AT.plusSeconds(10));
        TriageKnowledgeGapEvent firstTriage = new TriageKnowledgeGapEvent(
                issueKey, UUID.randomUUID(), List.of(), "Original triage summary", unitVector(), OCCURRED_AT);
        TriageKnowledgeGapEvent replayedTriage = new TriageKnowledgeGapEvent(
                issueKey,
                UUID.randomUUID(),
                List.of(),
                "Replayed triage summary",
                unitVector(),
                OCCURRED_AT.plusSeconds(20));

        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            tx.executeWithoutResult(status -> events.publishEvent(firstChatbot));
            tx.executeWithoutResult(status -> events.publishEvent(replayedChatbot));
            tx.executeWithoutResult(status -> events.publishEvent(firstTriage));
            tx.executeWithoutResult(status -> events.publishEvent(replayedTriage));
            return null;
        });

        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), answerId.toString()))
                .isEqualTo(1);
        assertThat(countBySourceRef(TwoTenantDatabases.tenantA(), issueKey)).isEqualTo(1);
        Map<String, Object> chatbotRow =
                TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "CHATBOT", answerId.toString());
        Map<String, Object> triageRow = TwoTenantDatabases.tenantA().queryForMap(SELECT_SIGNAL_SQL, "ISSUE", issueKey);
        assertThat(chatbotRow).containsEntry("text", "Original chatbot question");
        assertThat(triageRow).containsEntry("text", "Original triage summary");

        verify(workerJobs, times(1))
                .enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, (UUID) chatbotRow.get("knowledge_gap_signal_id"));
        verify(workerJobs, times(1))
                .enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, (UUID) triageRow.get("knowledge_gap_signal_id"));
        verify(workerJobs, times(2)).enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());
    }

    private static int countBySourceRef(JdbcTemplate db, String sourceRef) {
        Integer count = db.queryForObject(
                "SELECT count(*) FROM knowledge_gap_signal WHERE source_ref = ?", Integer.class, sourceRef);
        return count == null ? 0 : count;
    }

    private static float[] unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return vector;
    }

    private static void cleanTenant(JdbcTemplate db, List<String> sourceRefs) {
        for (String sourceRef : sourceRefs) {
            db.update("DELETE FROM knowledge_gap_signal WHERE source_ref = ?", sourceRef);
        }
        sourceRefs.clear();
    }

    private static TenantContext tenantContextOf(TenantScope scope) {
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

    @TestConfiguration(proxyBeanMethods = false)
    static class ListenersTestConfig {

        @Bean
        TenantJobService workerJobs() {
            return mock(TenantJobService.class);
        }

        @Bean
        TenantContext tenantContext(TenantScope scope) {
            return tenantContextOf(scope);
        }

        @Bean
        Clock fixedClock() {
            return Clock.fixed(RECEIVED_AT, ZoneOffset.UTC);
        }
    }
}
