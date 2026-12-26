package vn.tsolve.triage.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.service.GapSignalService;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.tracker.dto.ComplexReason;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.PossibleDuplicate;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.event.IssueReopenedEvent;
import vn.tsolve.triage.service.AssistSettings;
import vn.tsolve.triage.service.impl.IssueEmbeddingWriter;
import vn.tsolve.triage.service.impl.SuggestionGenerator;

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
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
class IssueEmbeddingRepositoryIT {
    private static final float[] QUERY = vector(1, 0);
    private static final String KEY = "EMB-1";

    @Autowired
    private IssueEmbeddingRepository issues;

    @Autowired
    private IssueEmbeddingWriter writer;

    @MockBean
    private GapSignalService signals;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private SolutionRetrieval tickets;

    @Autowired
    private AssistSettings settings;

    private JdbcTemplate db;
    private Long department;
    private UUID project;
    private UUID other;
    private UUID manager;

    @BeforeEach
    void seed() {
        db = TwoTenantDatabases.tenantA();
        department = db.queryForObject(
                "INSERT INTO department(name,status) VALUES ('Issue embeddings','ACTIVE') RETURNING department_id",
                Long.class);
        project = project("EMB");
        other = project("EMBOTHER");
        // Issue Assist is on only for a Project with a Project Manager (project-integration AC-015.7, AC-022.1).
        manager = db.queryForObject(
                "INSERT INTO app_user (email, full_name, status, created_at)"
                        + " VALUES (?, 'Embedding Manager', 'ACTIVE', now()) RETURNING id",
                UUID.class,
                "emb-pm-" + UUID.randomUUID() + "@acme.test");
        db.update(
                "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                manager,
                project);
    }

    private UUID project(String key) {
        return db.queryForObject(
                "INSERT INTO project(department_id,jira_project_key) VALUES (?,?) RETURNING public_id",
                UUID.class,
                department,
                key);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM issue_embedding WHERE project_id IN (?,?)", project, other);
        db.update(
                "DELETE FROM ticket_embedding WHERE ticket_id IN (SELECT ticket_id FROM ticket WHERE project_id IN (?,?))",
                project,
                other);
        db.update("DELETE FROM ticket WHERE project_id IN (?,?)", project, other);
        db.update("DELETE FROM project_membership WHERE user_id = ?", manager);
        db.update("DELETE FROM app_user WHERE id = ?", manager);
        db.update("DELETE FROM project WHERE public_id IN (?,?)", project, other);
        db.update("DELETE FROM department WHERE department_id = ?", department);
    }

    @Test
    void AC_011_1_AC_011_2_signalFailureRollsBackEmbeddingAndRetriesOnce_BUG_516() {
        doThrow(new IllegalStateException("Signal storage failed"))
                .doNothing()
                .when(signals)
                .recordInCurrentTransaction(any());
        String countSql = "SELECT count(*) FROM issue_embedding WHERE jira_issue_key = ? AND project_id = ?";
        var generator = generator();
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThatThrownBy(() -> generator.suggest(project, KEY, "VPN drops", null, false))
                    .isInstanceOf(IllegalStateException.class);
            verify(signals).recordInCurrentTransaction(any());
            assertThat(db.queryForObject(countSql, Integer.class, KEY, project)).isZero();

            assertThat(generator.suggest(project, KEY, "VPN drops", null, false))
                    .isPresent();
            assertThat(db.queryForObject(countSql, Integer.class, KEY, project)).isOne();
            verify(signals, times(2)).recordInCurrentTransaction(any());

            assertThat(generator.suggest(project, KEY, "VPN drops", null, false))
                    .isPresent();
            verifyNoMoreInteractions(signals);
            return null;
        });
    }

    @Test
    void AC_011_1_readsDepartmentPublicIdOrAnEmptyList() {
        UUID publicId =
                db.queryForObject("SELECT public_id FROM department WHERE department_id = ?", UUID.class, department);
        db.update("UPDATE project SET department_id = NULL WHERE public_id = ?", other);
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(issues.departmentIds(project)).containsExactly(publicId);
            assertThat(issues.departmentIds(other)).isEmpty();
            return null;
        });
    }

    @Test
    void AC_011_2_AC_007_2_AC_007_9_E7_retryReplacesVectorInOneOpenRowWithoutSelfMatch() {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(issues.upsert(KEY, project, vector(0, 1))).isTrue();
            assertThat(issues.mostSimilarOpen(project, "EMB-2", QUERY)).contains(new PossibleDuplicate(KEY, 0));
            assertThat(issues.upsert(KEY, project, QUERY)).isFalse();
            assertThat(issues.mostSimilarOpen(project, "EMB-2", QUERY)).contains(new PossibleDuplicate(KEY, 1));
            assertThat(issues.mostSimilarOpen(project, KEY, QUERY)).isEmpty();
            return null;
        });
        assertThat(db.queryForObject(
                        "SELECT count(*) FROM issue_embedding WHERE jira_issue_key = ?", Integer.class, KEY))
                .isOne();
    }

    @Test
    void AC_007_4_AC_007_5_retryKeepsIssueClosedUntilReopened_BUG_471() {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            var transaction = new TransactionTemplate(transactions);
            issues.upsert(KEY, project, vector(0, 1));
            transaction.executeWithoutResult(
                    status -> events.publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_NO_RESPONSE, null)));
            assertThat(issues.mostSimilarOpen(project, "EMB-2", QUERY)).isEmpty();

            issues.upsert(KEY, project, QUERY);
            assertThat(issues.mostSimilarOpen(project, "EMB-2", QUERY)).isEmpty();

            transaction.executeWithoutResult(status -> events.publishEvent(new IssueReopenedEvent(KEY, true)));
            assertThat(issues.mostSimilarOpen(project, "EMB-2", QUERY)).contains(new PossibleDuplicate(KEY, 1));
            return null;
        });
    }

    @Test
    void AC_007_3_AC_007_4_E9_onlyNearestOpenIssueInSameProjectExcludingSelf() {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            issues.upsert(KEY, project, QUERY);
            issues.upsert("EMBOTHER-1", other, QUERY);
            issues.upsert("EMB-2", project, vector(0.8f, 0.6f));
            issues.upsert("EMB-3", project, vector(0.96f, 0.28f));
            issues.upsert("EMB-4", project, QUERY);
            issues.setOpen("EMB-4", false);
            var match = issues.mostSimilarOpen(project, KEY, QUERY).orElseThrow();
            assertThat(match.issueKey()).isEqualTo("EMB-3");
            assertThat(match.similarity()).isCloseTo(0.96, within(0.00001));
            return null;
        });
    }

    @Test
    void AC_007_5_E8_E10_closeAndReopenApplyAfterCommitAndIgnoreMissingKeys() {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            events.publishEvent(new IssueClosedEvent("EMB-99", IssueOutcome.CLOSED_NO_RESPONSE, null));
            issues.upsert("EMB-2", project, QUERY);
            var transaction = new TransactionTemplate(transactions);
            transaction.executeWithoutResult(status -> {
                events.publishEvent(new IssueClosedEvent("EMB-2", IssueOutcome.CLOSED_NO_RESPONSE, null));
                assertThat(issues.mostSimilarOpen(project, KEY, QUERY)).isPresent();
            });
            assertThat(issues.mostSimilarOpen(project, KEY, QUERY)).isEmpty();
            transaction.executeWithoutResult(status -> events.publishEvent(new IssueReopenedEvent("EMB-2", true)));
            assertThat(issues.mostSimilarOpen(project, KEY, QUERY)).contains(new PossibleDuplicate("EMB-2", 1));
            return null;
        });
    }

    @Test
    void AC_006_3_AC_006_4_E5_onlyPublishedInScopeTicketsContributeToConfidenceAndSources() {
        ticket(project, "EMB-10", "NEEDS_UPDATE", QUERY);
        ticket(project, "EMB-11", "UNPUBLISHED", QUERY);
        ticket(other, "EMBOTHER-10", "PUBLISHED", QUERY);
        UUID expected = ticket(project, "EMB-12", "PUBLISHED", vector(0.8f, 0.6f));
        var generator = generator();
        var result = scope.runIn(
                TwoTenantDatabases.ACME,
                () -> generator.suggest(project, KEY, "VPN drops", null, false).orElseThrow());
        assertThat(result.bestTicketId()).isEqualTo(expected);
        assertThat(result.confidence()).isEqualTo(0.8);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.RESTRICTED_SOURCE);
        assertThat(result.sources()).singleElement().satisfies(source -> assertThat(source.id())
                .isEqualTo(expected.toString()));
    }

    private SuggestionGenerator generator() {
        var embeddings = mock(EmbeddingClient.class);
        when(embeddings.embedInJob(List.of("VPN drops"))).thenReturn(List.of(QUERY));
        LlmClient chat = mock(LlmClient.class);
        when(chat.chatInJob(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn("Restart VPN");
        return new SuggestionGenerator(
                embeddings,
                chat,
                tickets,
                (vector, minimum, limit) -> List.of(),
                new TriageProperties(0.7),
                settings,
                issues,
                writer);
    }

    private UUID ticket(UUID projectId, String key, String status, float[] vector) {
        var ids = db.queryForMap("""
                INSERT INTO ticket(source_ticket_id, project_id, source, status, solution_scope, title,
                                   symptoms, root_cause, resolution_steps, scope)
                VALUES (?, ?, 'CSV', ?, 'PROJECT', 'VPN', 'Drops', 'Cause', 'Restart', 'Scope')
                RETURNING ticket_id, public_id
                """, key, projectId, status);
        db.update(
                "INSERT INTO ticket_embedding(ticket_id, embedding, model) VALUES (?, CAST(? AS vector), 'bge-m3')",
                ids.get("ticket_id"),
                Arrays.toString(vector));
        return (UUID) ids.get("public_id");
    }

    private static float[] vector(float x, float y) {
        float[] vector = new float[EmbeddingClient.DIMENSIONS];
        vector[0] = x;
        vector[1] = y;
        return vector;
    }
}
