package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.service.impl.GapJobQueue;
import vn.tsolve.knowledgegap.service.impl.GapSignalServiceImpl;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(TwoTenantDatabases.class)
class GapSignalStoreIT {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T10:00:05Z");

    @Autowired
    private TenantScope workspace;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private KnowledgeGapSignalRepository signals;

    private TenantJobService workerJobs;
    private GapSignalServiceImpl service;
    private final List<UUID> createdSignalsA = new ArrayList<>();
    private final List<UUID> createdSignalsB = new ArrayList<>();

    @BeforeEach
    void setUp() {
        workerJobs = mock(TenantJobService.class);
        when(workerJobs.enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any()))
                .thenReturn(UUID.randomUUID());
        GapJobQueue jobQueue =
                new GapJobQueue(provider(TenantJobService.class, workerJobs), provider(WebJobQueue.class, null));
        service = new GapSignalServiceImpl(
                signals,
                jobQueue,
                transactionManager,
                provider(TenantContext.class, tenantContextOf(workspace)),
                provider(Clock.class, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC)));
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), createdSignalsA);
        cleanTenant(TwoTenantDatabases.tenantB(), createdSignalsB);
    }

    @Test
    void commitsSignalBeforeQueueingAndIsolatesBoundWorkspace_AC_001_3_AC_001_4() {
        UUID firstDepartment = UUID.randomUUID();
        UUID secondDepartment = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        String sourceRef = "ans-" + UUID.randomUUID();
        doAnswer(call -> {
                    UUID signalId = call.getArgument(1);
                    // A separate connection sees the row only after the REQUIRES_NEW store transaction committed.
                    Integer count = TwoTenantDatabases.tenantA()
                            .queryForObject(
                                    "SELECT count(*) FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                                    Integer.class,
                                    signalId);
                    assertThat(count).isEqualTo(1);
                    return UUID.randomUUID();
                })
                .when(workerJobs)
                .enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        Optional<UUID> storedId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.CHATBOT_WEB,
                        sourceRef,
                        List.of(firstDepartment, secondDepartment),
                        projectId,
                        "How do I configure SSO?",
                        unitVector(),
                        OCCURRED_AT)));

        assertThat(storedId).isPresent();
        createdSignalsA.add(storedId.get());
        verify(workerJobs).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, storedId.get());

        Map<String, Object> row = TwoTenantDatabases.tenantA()
                .queryForMap("SELECT * FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?", storedId.get());
        assertThat(row)
                .containsEntry("kind", "CHATBOT_WEB")
                .containsEntry("source_group", "CHATBOT")
                .containsEntry("source_ref", sourceRef)
                .containsEntry("department_id", firstDepartment)
                .containsEntry("project_id", projectId)
                .containsEntry("text", "How do I configure SSO?")
                .containsEntry("topic_id", null);

        Integer betaCount = TwoTenantDatabases.tenantB()
                .queryForObject(
                        "SELECT count(*) FROM knowledge_gap_signal WHERE source_ref = ?", Integer.class, sourceRef);
        assertThat(betaCount).isZero();
    }

    @Test
    void deduplicatesChatbotSignalsAcrossWebAndJiraAppButAllowsSameRefInIssueGroup_Edge1_AC_001_5() {
        String sharedRef = "ref-" + UUID.randomUUID();

        Optional<UUID> webId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.CHATBOT_WEB,
                        sharedRef,
                        List.of(),
                        null,
                        "Original web question",
                        unitVector(),
                        OCCURRED_AT)));
        assertThat(webId).isPresent();
        createdSignalsA.add(webId.get());

        Optional<UUID> duplicateWeb = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.CHATBOT_WEB,
                        sharedRef,
                        List.of(),
                        null,
                        "Replayed web question",
                        unitVector(),
                        OCCURRED_AT.plusSeconds(10))));
        Optional<UUID> duplicateJiraApp = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.CHATBOT_JIRA_APP,
                        sharedRef,
                        List.of(),
                        null,
                        "Duplicate in Jira App",
                        unitVector(),
                        OCCURRED_AT.plusSeconds(20))));

        assertThat(duplicateWeb).isEmpty();
        assertThat(duplicateJiraApp).isEmpty();

        // The same source_ref in the ISSUE group is distinct from CHATBOT.
        Optional<UUID> issueId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.ISSUE,
                        sharedRef,
                        List.of(),
                        null,
                        "Issue with same ref",
                        unitVector(),
                        OCCURRED_AT.plusSeconds(30))));
        assertThat(issueId).isPresent();
        createdSignalsA.add(issueId.get());

        verify(workerJobs, times(1)).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, webId.get());
        verify(workerJobs, times(1)).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, issueId.get());
        verify(workerJobs, times(2)).enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        Integer chatbotCount = TwoTenantDatabases.tenantA()
                .queryForObject(
                        "SELECT count(*) FROM knowledge_gap_signal WHERE source_group = 'CHATBOT' AND source_ref = ?",
                        Integer.class,
                        sharedRef);
        String storedChatbotText = TwoTenantDatabases.tenantA()
                .queryForObject(
                        "SELECT text FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                        String.class,
                        webId.get());
        assertThat(chatbotCount).isEqualTo(1);
        assertThat(storedChatbotText).isEqualTo("Original web question");
    }

    @Test
    void deduplicatesIssueSignalsAndQueuesOnlyOnce_Edge1_AC_001_5() {
        String issueKey = "SUP-" + UUID.randomUUID();
        String nextIssueKey = "SUP-" + UUID.randomUUID();

        Optional<UUID> firstId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.ISSUE,
                        issueKey,
                        List.of(),
                        null,
                        "Original issue summary",
                        unitVector(),
                        OCCURRED_AT)));
        assertThat(firstId).isPresent();
        createdSignalsA.add(firstId.get());

        Optional<UUID> duplicateId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.ISSUE,
                        issueKey,
                        List.of(),
                        null,
                        "Duplicate issue summary",
                        unitVector(),
                        OCCURRED_AT.plusSeconds(15))));
        assertThat(duplicateId).isEmpty();

        // A later distinct signal still stores cleanly after the ON CONFLICT DO NOTHING duplicate.
        Optional<UUID> nextId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.ISSUE,
                        nextIssueKey,
                        List.of(),
                        null,
                        "Next issue summary",
                        unitVector(),
                        OCCURRED_AT.plusSeconds(30))));
        assertThat(nextId).isPresent();
        createdSignalsA.add(nextId.get());

        verify(workerJobs, times(1)).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, firstId.get());
        verify(workerJobs, times(1)).enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, nextId.get());
        verify(workerJobs, times(2)).enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any());

        Integer count = TwoTenantDatabases.tenantA()
                .queryForObject(
                        "SELECT count(*) FROM knowledge_gap_signal WHERE source_group = 'ISSUE' AND source_ref = ?",
                        Integer.class,
                        issueKey);
        assertThat(count).isEqualTo(1);
    }

    @Test
    void keepsCommittedSignalUngroupedWhenJobQueueFails_Edge3_AC_001_7() {
        when(workerJobs.enqueueFromRequest(eq(GapJobQueue.GROUP_JOB_TYPE), any()))
                .thenThrow(new IllegalStateException("Jobs database down"));
        String sourceRef = "ans-qdown-" + UUID.randomUUID();

        Optional<UUID> storedId = workspace.runIn(
                TwoTenantDatabases.ACME,
                () -> service.record(new GapSignalInput(
                        GapSignalKind.CHATBOT_WEB,
                        sourceRef,
                        List.of(),
                        null,
                        "Question stored despite queue outage",
                        unitVector(),
                        OCCURRED_AT)));

        assertThat(storedId).isPresent();
        createdSignalsA.add(storedId.get());
        Map<String, Object> row = TwoTenantDatabases.tenantA()
                .queryForMap(
                        "SELECT source_ref, topic_id FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?",
                        storedId.get());
        assertThat(row).containsEntry("source_ref", sourceRef).containsEntry("topic_id", null);
    }

    private static float[] unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return vector;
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

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }

    private static void cleanTenant(JdbcTemplate db, List<UUID> signalIds) {
        for (UUID signalId : signalIds) {
            db.update("DELETE FROM knowledge_gap_signal WHERE knowledge_gap_signal_id = ?", signalId);
        }
        signalIds.clear();
    }
}
