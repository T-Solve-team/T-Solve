package vn.tsolve.tracker.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.CountdownPause;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository.PendingCountdown;
import vn.tsolve.tracker.repository.SuggestionResultRepository.RunningCountdown;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.impl.CountdownTestFactory;
import vn.tsolve.workspace.hours.WorkingTimeCalculator;

/**
 * What only PostgreSQL can show: the UUID keys, the JSONB write and the conditional update that guards a second run.
 */
@SpringBootTest
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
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
class SuggestionResultRepositoryIT {

    @ServiceConnection
    static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    static {
        DB.start();
    }

    private static final String SOURCES =
            "[{\"type\":\"TICKET\",\"id\":\"ITSUP-7\",\"title\":\"VPN reconnect loop\",\"similarity\":0.91}]";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SuggestionResultRepository repository;

    @Autowired
    private IssueAssistEventRepository eventRepository;

    @Autowired
    private CountdownPauseRepository pauseRepository;

    @Autowired
    private IssueAssistRecorder recorder;

    @Autowired
    private ApplicationContext applicationContext;

    private UUID projectId;
    private SuggestionResult saved;

    @BeforeEach
    void seed() {
        jdbc.update("DELETE FROM issue_assist_event");
        jdbc.update("DELETE FROM tracker_countdown_pause");
        jdbc.update("DELETE FROM suggestion_result");
        jdbc.update("DELETE FROM app_user");
        jdbc.update("DELETE FROM ticket");
        jdbc.update("UPDATE department SET default_project_id = NULL");
        jdbc.update("DELETE FROM project");
        jdbc.update("DELETE FROM department");
        long department =
                jdbc.queryForObject("INSERT INTO department (name) VALUES ('IT') RETURNING department_id", Long.class);
        projectId = jdbc.queryForObject(
                "INSERT INTO project (department_id, jira_project_key) VALUES (?, 'ITSUP') RETURNING public_id",
                UUID.class,
                department);
        saved = repository.saveAndFlush(
                new SuggestionResult(projectId, "ITSUP-1", "VPN drops every hour", "Reconnect fails.", Instant.now()));
    }

    @Test
    void storesTheIssueTextUnderAUuidKeyTheJobFindsItBy_AC_011_1() {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT suggestion_id, project_id, issue_summary, issue_description
                  FROM suggestion_result WHERE jira_issue_key = 'ITSUP-1'
                """);

        assertThat(saved.getId()).isNotNull();
        assertThat(row.get("suggestion_id")).isEqualTo(saved.getId());
        assertThat(row.get("project_id")).isEqualTo(projectId);
        assertThat(row.get("issue_summary")).isEqualTo("VPN drops every hour");
        assertThat(row.get("issue_description")).isEqualTo("Reconnect fails.");
        assertThat(repository.findById(saved.getId()))
                .map(SuggestionResult::getJiraIssueKey)
                .contains("ITSUP-1");
    }

    @Test
    void insertsANewResultWithNoSourcesAndNoSuggestion_AC_011_5() {
        Map<String, Object> row = row();

        assertThat(row.get("sources")).isEqualTo("[]");
        assertThat(row.get("suggested_solution")).isNull();
    }

    @Test
    void storesTheSourcesAsJsonAndTheSuggestedSolution_AC_011_4() {
        int changed = repository.fillSuggestion("ITSUP-1", SOURCES, "Update the VPN client to 5.2.");

        Map<String, Object> row = row();
        assertThat(changed).isEqualTo(1);
        assertThat(row.get("first_type")).isEqualTo("TICKET");
        assertThat(row.get("suggested_solution")).isEqualTo("Update the VPN client to 5.2.");
        assertThat(row.get("reporter_answer")).isNull();
    }

    @Test
    void findsAStoredTicketSourceRestrictedToItsProject_BUG_527_AC_005_15() {
        UUID department = ticket("ITSUP-7", "DEPARTMENT");
        UUID restricted = ticket("ITSUP-8", "PROJECT");
        repository.fillSuggestion("ITSUP-1", sources(department, restricted), "Update the VPN client to 5.2.");

        assertThat(repository.hasProjectScopeSource(saved.getId())).isTrue();
    }

    @Test
    void findsNoRestrictedSourceAmongOpenTicketsWikiOrUnreadableSources_BUG_527() {
        UUID department = ticket("ITSUP-7", "DEPARTMENT");
        UUID restricted = ticket("ITSUP-8", "PROJECT");
        repository.fillSuggestion(
                "ITSUP-1",
                "[{\"type\":\"TICKET\",\"id\":\"" + department + "\"},"
                        + "{\"type\":\"WIKI\",\"id\":\"" + restricted + "\",\"title\":\"VPN\"},"
                        + "{\"type\":\"TICKET\",\"id\":\"not-a-uuid\"}]",
                "Update the VPN client to 5.2.");
        UUID other = repository
                .saveAndFlush(new SuggestionResult(projectId, "ITSUP-2", "VPN", "Fails.", Instant.now()))
                .getId();
        jdbc.update("UPDATE suggestion_result SET sources_used = '{}'::jsonb WHERE suggestion_id = ?", other);

        assertThat(repository.hasProjectScopeSource(saved.getId())).isFalse();
        assertThat(repository.hasProjectScopeSource(other)).isFalse();
    }

    private UUID ticket(String key, String solutionScope) {
        return jdbc.queryForObject("""
                INSERT INTO ticket (source_ticket_id, project_id, source, status, title, symptoms, root_cause,
                    resolution_steps, scope, solution_scope)
                VALUES (?, ?, 'CSV', 'PUBLISHED', 'VPN issue', 'Symptoms', 'Cause', 'Steps', 'Scope', ?)
                RETURNING public_id
                """, UUID.class, key, projectId, solutionScope);
    }

    private static String sources(UUID... ticketIds) {
        return Arrays.stream(ticketIds)
                .map(id -> "{\"type\":\"TICKET\",\"id\":\"" + id + "\",\"title\":\"VPN\",\"similarity\":0.9}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    @Test
    void neverOverwritesAStoredSuggestion_AC_011_7() {
        repository.fillSuggestion("ITSUP-1", SOURCES, "Update the VPN client to 5.2.");

        int changed = repository.fillSuggestion("ITSUP-1", "[]", "Something else.");

        assertThat(changed).isZero();
        assertThat(row().get("suggested_solution")).isEqualTo("Update the VPN client to 5.2.");
    }

    @Test
    void changesNothingForAnIssueWithNoResult_AC_011_7() {
        assertThat(repository.fillSuggestion("ITSUP-404", SOURCES, "Update the VPN client to 5.2."))
                .isZero();
    }

    @Test
    void recordsTheCommentOnceAndNeverReplacesIt_AC_012_3_AC_012_4() {
        Instant first = Instant.parse("2026-11-07T10:00:00Z");

        int changed = repository.markCommented(saved.getId(), "10042", first);
        int again = repository.markCommented(saved.getId(), "10099", Instant.parse("2026-11-07T11:00:00Z"));

        assertThat(changed).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.hasComment()).isTrue();
            assertThat(result.getJiraCommentId()).isEqualTo("10042");
            assertThat(result.getCommentedAt()).isEqualTo(first);
        });
    }

    @Test
    void insertsANewResultWithNoComment_AC_012_3() {
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(result -> assertThat(result.hasComment()).isFalse());
    }

    @Test
    void keysTheTableByUuidAndReferencesTheProjectsPublicId_AC_003_1() {
        assertThat(jdbc.queryForList("""
                        SELECT column_name || ':' || data_type FROM information_schema.columns
                         WHERE table_name = 'suggestion_result' AND column_name IN ('suggestion_id', 'project_id', 'job_ref')
                        """, String.class))
                .containsExactlyInAnyOrder("suggestion_id:uuid", "project_id:uuid");
        assertThat(jdbc.queryForObject("""
                        SELECT ccu.column_name FROM information_schema.table_constraints tc
                          JOIN information_schema.constraint_column_usage ccu USING (constraint_name)
                         WHERE tc.table_name = 'suggestion_result' AND tc.constraint_type = 'FOREIGN KEY'
                           AND ccu.table_name = 'project'
                        """, String.class)).isEqualTo("public_id");
    }

    @Test
    void mapsIssueAssistAndOd10ColumnsAndEnforcesCheckConstraints_AC_021_6() {
        UUID resolverId = insertUser("resolver@acme.test", "Alice Nguyen");
        UUID bestTicketId = UUID.randomUUID();
        jdbc.update("""
                UPDATE suggestion_result
                   SET confidence = 0.875,
                       classification = 'COMPLEX',
                       complex_reason = 'POSSIBLE_DUPLICATE',
                       duplicate_issue_key = 'ITSUP-99',
                       duplicate_similarity = 0.912,
                       best_ticket_id = ?,
                       resolver_id = ?
                 WHERE suggestion_id = ?
                """, bestTicketId, resolverId, saved.getId());

        assertThat(repository.findByJiraIssueKey("ITSUP-1")).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isNull();
            assertThat(result.getResolverId()).isEqualTo(resolverId);
            assertThat(result.getCountdownAttempts()).isZero();
            assertThat(result.getConfidence()).isEqualByComparingTo(new BigDecimal("0.875"));
            assertThat(result.getClassification()).isEqualTo("COMPLEX");
            assertThat(result.getComplexReason()).isEqualTo("POSSIBLE_DUPLICATE");
            assertThat(result.getDuplicateIssueKey()).isEqualTo("ITSUP-99");
            assertThat(result.getDuplicateSimilarity()).isEqualByComparingTo(new BigDecimal("0.912"));
            assertThat(result.getBestTicketId()).isEqualTo(bestTicketId);
        });

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE suggestion_result SET outcome = 'BOGUS' WHERE suggestion_id = ?", saved.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE suggestion_result SET duplicate_decision = 'MAYBE' WHERE suggestion_id = ?",
                        saved.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE suggestion_result SET countdown_state = 'PAUSED' WHERE suggestion_id = ?",
                        saved.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // resolver_id FK is ON DELETE SET NULL.
        jdbc.update("DELETE FROM app_user WHERE id = ?", resolverId);
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(result -> assertThat(result.getResolverId()).isNull());
    }

    @Test
    void updatesOutcomeResolverAndCountdownConditionally_AC_021_6() {
        UUID resolverId = insertUser("resolver@acme.test", "Alice Nguyen");
        Instant commentedAt = Instant.parse("2026-12-09T09:00:00Z");

        assertThat(repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER))
                .isEqualTo(1);
        assertThat(repository.updateResolver(saved.getId(), resolverId)).isEqualTo(1);
        assertThat(repository.markCountdownPending(saved.getId(), commentedAt)).isEqualTo(1);
        assertThat(repository.markCountdownPending(saved.getId(), commentedAt.plusSeconds(60)))
                .isZero();

        assertThat(repository.updateOutcome(saved.getId(), IssueOutcome.HANDED_TO_PERSON))
                .isEqualTo(1);
        assertThat(repository.stopRunningCountdown(saved.getId())).isEqualTo(1);
        assertThat(repository.stopRunningCountdown(saved.getId())).isZero();
        assertThat(repository.markCountdownPending(saved.getId(), commentedAt.plusSeconds(120)))
                .isZero();

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.HANDED_TO_PERSON);
            assertThat(result.getResolverId()).isEqualTo(resolverId);
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
            assertThat(result.getCountdownFrom()).isEqualTo(commentedAt);
        });
    }

    @Test
    void eventTextCheckAllowsOnlyAnsweredAndEnforcesEventChecks_E76_AC_021_7() {
        Instant now = Instant.parse("2026-12-09T10:00:00Z");

        assertThat(eventRepository.insertIfAbsent(
                        saved.getId(),
                        "ANSWERED",
                        now,
                        "REPORTER",
                        null,
                        null,
                        null,
                        "SOLVED",
                        "One-line note",
                        "ans-1"))
                .isEqualTo(1);

        assertThatThrownBy(() -> eventRepository.insertIfAbsent(
                        saved.getId(),
                        "HANDED_OVER",
                        now,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        "BELOW_THRESHOLD",
                        "Forbidden body",
                        null))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> eventRepository.insertIfAbsent(
                        saved.getId(), "UNKNOWN_TYPE", now, "SYSTEM", null, null, null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> eventRepository.insertIfAbsent(
                        saved.getId(), "COMMENTED", now, "BOT", null, null, null, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void dedupeIndexRecordsOnceAndAllowsMultipleNullDedupeKeys_E69_AC_021_6() {
        Instant now = Instant.parse("2026-12-09T10:00:00Z");
        TimelineEvent handOver = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                "NO_DEFAULT_RESOLVER",
                null,
                "handover:initial");

        recorder.record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, null, List.of(handOver));
        recorder.record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, null, List.of(handOver));

        assertThat(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId()))
                .hasSize(1);

        // NULL dedupe_key rows are not deduplicated by the partial unique index.
        assertThat(eventRepository.insertIfAbsent(
                        saved.getId(), "ACTION_FAILED", now, "SYSTEM", null, null, null, "R1", null, null))
                .isEqualTo(1);
        assertThat(eventRepository.insertIfAbsent(
                        saved.getId(), "ACTION_FAILED", now, "SYSTEM", null, null, null, "R2", null, null))
                .isEqualTo(1);
        assertThat(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId()))
                .hasSize(3);
    }

    @Test
    void replayedRecordWithDifferentOutcomeAndResolverChangesNothing_E69_AC_021_6() {
        UUID originalResolver = insertUser("alice@acme.test", "Alice Nguyen");
        UUID laterResolver = insertUser("bob@acme.test", "Bob Le");
        Instant t1 = Instant.parse("2026-12-09T09:00:00Z");
        Instant t2 = Instant.parse("2026-12-09T11:00:00Z");
        TimelineEvent commented = new TimelineEvent(
                TimelineEventType.COMMENTED, t1, ActorType.SYSTEM, null, null, null, null, null, "commented:1");
        TimelineEvent handedOver = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                t2,
                ActorType.SYSTEM,
                null,
                laterResolver,
                null,
                "REPORTER_COMMENTED",
                null,
                "handover:1");

        recorder.record("ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, null, List.of(commented));
        recorder.record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, laterResolver, List.of(handedOver));

        // Replay the earlier COMMENTED event with a different outcome and resolver: must leave newer state intact.
        recorder.record("ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, originalResolver, List.of(commented));

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.HANDED_TO_PERSON);
            assertThat(result.getResolverId()).isEqualTo(laterResolver);
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
            assertThat(result.getCountdownFrom()).isEqualTo(t1);
        });
        assertThat(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId()))
                .hasSize(2);
    }

    @Test
    void timelineOldestFirstStableOnEqualTimesAndCascadesOnDelete_E78_AC_021_6() {
        Instant earlier = Instant.parse("2026-12-09T09:00:00Z");
        Instant sameTime = Instant.parse("2026-12-09T10:00:00Z");
        UUID id1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID id2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID id3 = UUID.fromString("00000000-0000-0000-0000-000000000003");

        insertEventWithId(id3, saved.getId(), "CLOSED", sameTime, "R3");
        insertEventWithId(id1, saved.getId(), "HANDED_OVER", sameTime, "R1");
        insertEventWithId(id2, saved.getId(), "REASSIGNED", sameTime, "R2");
        eventRepository.insertIfAbsent(
                saved.getId(), "COMMENTED", earlier, "SYSTEM", null, null, null, null, null, "c1");

        List<IssueAssistEvent> ordered = eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId());

        assertThat(ordered)
                .extracting(IssueAssistEvent::getEventType)
                .containsExactly(
                        TimelineEventType.COMMENTED,
                        TimelineEventType.HANDED_OVER,
                        TimelineEventType.REASSIGNED,
                        TimelineEventType.CLOSED);
        assertThat(ordered.subList(1, 4)).extracting(IssueAssistEvent::getId).containsExactly(id1, id2, id3);

        // ON DELETE CASCADE removes timeline rows when the suggestion_result row is deleted.
        jdbc.update("DELETE FROM suggestion_result WHERE suggestion_id = ?", saved.getId());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM issue_assist_event", Integer.class))
                .isZero();
    }

    @Test
    void recorderStartsPendingOnCommentedAndStopsOnHandOver_AC_021_6() {
        UUID resolverId = insertUser("resolver@acme.test", "Alice Nguyen");
        Instant t1 = Instant.parse("2026-12-09T09:00:00Z");
        Instant t2 = Instant.parse("2026-12-09T11:00:00Z");

        recorder.record(
                "ITSUP-1",
                IssueOutcome.WAITING_FOR_REPORTER,
                null,
                List.of(new TimelineEvent(
                        TimelineEventType.COMMENTED, t1, ActorType.SYSTEM, null, null, null, null, null, "c-1")));

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.WAITING_FOR_REPORTER);
            assertThat(result.getCountdownState()).isEqualTo("PENDING");
            assertThat(result.getCountdownFrom()).isEqualTo(t1);
        });

        recorder.record(
                "ITSUP-1",
                IssueOutcome.HANDED_TO_PERSON,
                resolverId,
                List.of(new TimelineEvent(
                        TimelineEventType.HANDED_OVER,
                        t2,
                        ActorType.SYSTEM,
                        null,
                        resolverId,
                        null,
                        "REPORTER_COMMENTED",
                        null,
                        "ho-1")));

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.HANDED_TO_PERSON);
            assertThat(result.getResolverId()).isEqualTo(resolverId);
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
        });
    }

    @Test
    void secondCommentedDoesNotRestartStoppedCountdown_AC_016_3() {
        UUID resolverId = insertUser("resolver@acme.test", "Alice Nguyen");
        Instant t1 = Instant.parse("2026-12-09T09:00:00Z");
        Instant t2 = Instant.parse("2026-12-09T11:00:00Z");
        Instant t3 = Instant.parse("2026-12-09T12:00:00Z");

        recorder.record(
                "ITSUP-1",
                IssueOutcome.WAITING_FOR_REPORTER,
                null,
                List.of(new TimelineEvent(
                        TimelineEventType.COMMENTED, t1, ActorType.SYSTEM, null, null, null, null, null, "c-1")));
        recorder.record(
                "ITSUP-1",
                IssueOutcome.HANDED_TO_PERSON,
                resolverId,
                List.of(new TimelineEvent(
                        TimelineEventType.HANDED_OVER,
                        t2,
                        ActorType.SYSTEM,
                        null,
                        resolverId,
                        null,
                        "REPORTER_COMMENTED",
                        null,
                        "ho-1")));
        recorder.record(
                "ITSUP-1",
                IssueOutcome.WAITING_FOR_REPORTER,
                null,
                List.of(new TimelineEvent(
                        TimelineEventType.COMMENTED, t3, ActorType.SYSTEM, null, null, null, null, null, "c-2")));

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
            assertThat(result.getCountdownFrom()).isEqualTo(t1);
        });
    }

    @Test
    void recorderMarksDuplicateConfirmedAtomicallyWithDuplicateLinkedEvent_AC_020_1() {
        Instant t1 = Instant.parse("2026-12-10T10:30:00Z");
        TimelineEvent linked = new TimelineEvent(
                TimelineEventType.DUPLICATE_LINKED,
                t1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-linked");

        recorder.record("ITSUP-1", null, null, List.of(linked));
        recorder.record("ITSUP-1", null, null, List.of(linked));

        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getDuplicateDecision()).isEqualTo("CONFIRMED"));
        assertThat(repository.markDuplicateConfirmed(saved.getId())).isZero();
        assertThat(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId()))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.getEventType()).isEqualTo(TimelineEventType.DUPLICATE_LINKED);
                    assertThat(event.getActorType()).isEqualTo(ActorType.SYSTEM);
                    assertThat(event.getOccurredAt()).isEqualTo(t1);
                });
    }

    @Test
    void recorderMarksDuplicateDismissedOnceAndNeverOverwritesConfirmed_E84_AC_020_2() {
        Instant t1 = Instant.parse("2026-12-10T10:45:00Z");
        TimelineEvent dismissed = new TimelineEvent(
                TimelineEventType.DUPLICATE_DISMISSED,
                t1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-dismissed");

        recorder.record("ITSUP-1", null, null, List.of(dismissed));
        recorder.record("ITSUP-1", null, null, List.of(dismissed));

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getDuplicateDecision()).isEqualTo("DISMISSED");
            assertThat(result.getCountdownState()).isNull();
        });
        assertThat(repository.markDuplicateDismissed(saved.getId())).isZero();
        assertThat(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(saved.getId()))
                .singleElement()
                .satisfies(event -> {
                    assertThat(event.getEventType()).isEqualTo(TimelineEventType.DUPLICATE_DISMISSED);
                    assertThat(event.getActorType()).isEqualTo(ActorType.SYSTEM);
                    assertThat(event.getOccurredAt()).isEqualTo(t1);
                });

        // Confirming afterwards updates the decision; a subsequent markDuplicateDismissed never overwrites CONFIRMED.
        assertThat(repository.markDuplicateConfirmed(saved.getId())).isEqualTo(1);
        assertThat(repository.markDuplicateDismissed(saved.getId())).isZero();
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getDuplicateDecision()).isEqualTo("CONFIRMED"));
    }

    @Test
    void countdownPauseTableEnforcesSingletonRow_AC_021_6() {
        jdbc.update("INSERT INTO tracker_countdown_pause (suspended_at) VALUES (now())");

        assertThatThrownBy(() -> jdbc.update("INSERT INTO tracker_countdown_pause (jira_lost_at) VALUES (now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO tracker_countdown_pause (singleton) VALUES (false)"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void countdownPauseRepositoryPersistsAndClearsSingletonMarker_AC_018_6() {
        Instant t1 = Instant.parse("2026-12-14T02:00:00Z");
        Instant t2 = Instant.parse("2026-12-14T05:00:00Z");

        assertThat(pauseRepository.findBySingletonTrue()).isEmpty();

        CountdownPause pause = CountdownPause.unpaused();
        pause.markSuspended(t1);
        pause.markJiraLost(t2);
        pauseRepository.saveAndFlush(pause);

        CountdownPause loaded = pauseRepository.findBySingletonTrue().orElseThrow();
        assertThat(loaded.getId()).isNotNull();
        assertThat(loaded.isSingleton()).isTrue();
        assertThat(loaded.getSuspendedAt()).isEqualTo(t1);
        assertThat(loaded.getJiraLostAt()).isEqualTo(t2);
        assertThat(loaded.getPausedSince()).isEqualTo(t1);

        loaded.clearAll();
        pauseRepository.saveAndFlush(loaded);

        assertThat(pauseRepository.findBySingletonTrue()).hasValueSatisfying(cleared -> {
            assertThat(cleared.isPaused()).isFalse();
            assertThat(cleared.getSuspendedAt()).isNull();
            assertThat(cleared.getJiraLostAt()).isNull();
            assertThat(cleared.getPausedSince()).isNull();
        });
    }

    @Test
    void pausesWhenTwoTicksInsertThePauseRowAtOnce_BUG_455() {
        assertThat(pauseRepository.insertSingletonIfMissing()).isEqualTo(1);
        assertThat(pauseRepository.insertSingletonIfMissing()).isZero();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM tracker_countdown_pause", Integer.class))
                .isEqualTo(1);
        assertThat(pauseRepository.findBySingletonTrue()).hasValueSatisfying(row -> {
            assertThat(row.getId()).isNotNull();
            assertThat(row.isSingleton()).isTrue();
            assertThat(row.isPaused()).isFalse();
            assertThat(row.getSuspendedAt()).isNull();
            assertThat(row.getJiraLostAt()).isNull();
            assertThat(row.getPausedSince()).isNull();
        });
    }

    @Test
    void claimsRowConditionallyUntilClaimExpiresAndPreventsOverlap_row_86() {
        Instant commentedAt = Instant.parse("2026-12-14T01:00:00Z");
        Instant dueAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant now = Instant.parse("2026-12-14T02:05:00Z");
        Instant claimUntil = now.plus(Duration.ofMinutes(12));

        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), commentedAt);
        assertThat(repository.startCountdown(saved.getId(), dueAt)).isEqualTo(1);
        assertThat(repository.startCountdown(saved.getId(), dueAt.plusSeconds(60)))
                .isZero();

        // First tick claims the row; an overlapping tick before claim expiry sees 0 rows claimed and skips it.
        assertThat(repository.claimCountdown(saved.getId(), "REMINDER_DUE", now, claimUntil))
                .isEqualTo(1);
        assertThat(repository.claimCountdown(
                        saved.getId(), "REMINDER_DUE", now.plus(Duration.ofMinutes(5)), claimUntil.plusSeconds(60)))
                .isZero();
        assertThat(repository.findDueCountdowns(now.plus(Duration.ofMinutes(5)), PageRequest.of(0, 50)))
                .isEmpty();

        // Wrong expected state does not claim even after expiry.
        Instant afterExpiry = claimUntil.plusSeconds(1);
        assertThat(repository.claimCountdown(
                        saved.getId(), "CLOSE_DUE", afterExpiry, afterExpiry.plus(Duration.ofMinutes(12))))
                .isZero();

        // Once expired, a later tick can claim it again.
        assertThat(repository.findDueCountdowns(afterExpiry, PageRequest.of(0, 50)))
                .extracting(SuggestionResult::getId)
                .containsExactly(saved.getId());
        assertThat(repository.claimCountdown(
                        saved.getId(), "REMINDER_DUE", afterExpiry, afterExpiry.plus(Duration.ofMinutes(12))))
                .isEqualTo(1);

        // Recording an attempt increments countdown_attempts and holds the row until retryAt.
        Instant retryAt = afterExpiry.plus(Duration.ofMinutes(15));
        assertThat(repository.recordAttemptAndHoldUntil(saved.getId(), retryAt)).isEqualTo(1);
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getCountdownAttempts()).isEqualTo(1);
            assertThat(result.getCountdownClaimedUntil()).isEqualTo(retryAt);
        });
    }

    @Test
    void findsDueCountdownsOldestFirstUpToBatchLimitAndShiftsRunningRows_AC_018_6_row_86() {
        Instant base = Instant.parse("2026-12-14T02:00:00Z");
        Instant now = base.plus(Duration.ofHours(2));

        // Seed 60 due rows (reverse insertion order to verify ORDER BY countdown_due_at ASC) plus non-due/stopped rows.
        for (int i = 59; i >= 0; i--) {
            Instant due = base.plusSeconds(i * 60L);
            jdbc.update("""
                    INSERT INTO suggestion_result (
                        project_id, jira_issue_key, outcome, countdown_state, countdown_from, countdown_due_at
                    ) VALUES (?, ?, 'WAITING_FOR_REPORTER', 'REMINDER_DUE', ?, ?)
                    """, projectId, "ITSUP-DUE-" + i, Timestamp.from(base), Timestamp.from(due));
        }
        // Future due row, STOPPED row, FINISHED row, and PENDING row must not appear in findDueCountdowns.
        jdbc.update("""
                INSERT INTO suggestion_result (
                    project_id, jira_issue_key, outcome, countdown_state, countdown_from, countdown_due_at
                ) VALUES (?, 'ITSUP-FUTURE', 'WAITING_FOR_REPORTER', 'REMINDER_DUE', ?, ?)
                """, projectId, Timestamp.from(base), Timestamp.from(now.plusSeconds(60)));
        jdbc.update("""
                INSERT INTO suggestion_result (
                    project_id, jira_issue_key, outcome, countdown_state, countdown_from, countdown_due_at
                ) VALUES (?, 'ITSUP-STOPPED', 'HANDED_TO_PERSON', 'STOPPED', ?, ?)
                """, projectId, Timestamp.from(base), Timestamp.from(base));
        jdbc.update("""
                INSERT INTO suggestion_result (
                    project_id, jira_issue_key, outcome, countdown_state, countdown_from, countdown_due_at
                ) VALUES (?, 'ITSUP-FINISHED', 'CLOSED_NO_RESPONSE', 'FINISHED', ?, ?)
                """, projectId, Timestamp.from(base), Timestamp.from(base));
        UUID pendingId = jdbc.queryForObject("""
                INSERT INTO suggestion_result (
                    project_id, jira_issue_key, outcome, countdown_state, countdown_from
                ) VALUES (?, 'ITSUP-PENDING', 'WAITING_FOR_REPORTER', 'PENDING', ?)
                RETURNING suggestion_id
                """, UUID.class, projectId, Timestamp.from(base));

        List<SuggestionResult> firstBatch = repository.findDueCountdowns(now, PageRequest.of(0, 50));
        assertThat(firstBatch).hasSize(50);
        assertThat(firstBatch.get(0).getJiraIssueKey()).isEqualTo("ITSUP-DUE-0");
        assertThat(firstBatch.get(49).getJiraIssueKey()).isEqualTo("ITSUP-DUE-49");

        // Claiming the first 50 leaves the remaining 10 for the next tick.
        Instant claimUntil = now.plus(Duration.ofMinutes(12));
        for (SuggestionResult row : firstBatch) {
            assertThat(repository.claimCountdown(row.getId(), "REMINDER_DUE", now, claimUntil))
                    .isEqualTo(1);
        }
        List<SuggestionResult> secondBatch = repository.findDueCountdowns(now, PageRequest.of(0, 50));
        assertThat(secondBatch).hasSize(10);
        assertThat(secondBatch.get(0).getJiraIssueKey()).isEqualTo("ITSUP-DUE-50");
        assertThat(secondBatch.get(9).getJiraIssueKey()).isEqualTo("ITSUP-DUE-59");

        // Releasing a claim makes it due again; shiftDueAt and shiftPendingFrom update only their expected states.
        UUID firstDueId = firstBatch.get(0).getId();
        assertThat(repository.releaseClaim(firstDueId)).isEqualTo(1);
        Instant shiftedDue = base.plus(Duration.ofHours(5));
        Instant shiftedFrom = base.plus(Duration.ofHours(3));
        assertThat(repository.shiftDueAt(firstDueId, shiftedDue)).isEqualTo(1);
        assertThat(repository.shiftDueAt(pendingId, shiftedDue)).isZero();
        assertThat(repository.shiftPendingFrom(pendingId, shiftedFrom)).isEqualTo(1);
        assertThat(repository.shiftPendingFrom(firstDueId, shiftedFrom)).isZero();

        assertThat(repository.findById(firstDueId)).hasValueSatisfying(result -> {
            assertThat(result.getCountdownDueAt()).isEqualTo(shiftedDue);
            assertThat(result.getCountdownClaimedUntil()).isNull();
        });
        assertThat(repository.findById(pendingId)).hasValueSatisfying(result -> assertThat(result.getCountdownFrom())
                .isEqualTo(shiftedFrom));
        // 60 due + 1 future + 1 pending = 62 running countdowns (STOPPED, FINISHED and null excluded).
        assertThat(repository.findRunningCountdowns()).hasSize(62);
    }

    @Test
    void findsTheNextDuePageAfterTheLastRow_BUG_457() {
        Instant sameDue = Instant.parse("2026-12-14T02:00:00Z");
        Instant laterDue = Instant.parse("2026-12-14T02:05:00Z");
        Instant now = Instant.parse("2026-12-14T02:10:00Z");
        UUID id1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID id2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID id3 = UUID.fromString("00000000-0000-0000-0000-000000000003");

        jdbc.update("""
                INSERT INTO suggestion_result (
                    suggestion_id, project_id, jira_issue_key, outcome, countdown_state, countdown_from,
                    countdown_due_at
                ) VALUES (?, ?, 'ITSUP-DUE-LATER', 'WAITING_FOR_REPORTER', 'CLOSE_DUE', ?, ?)
                """, id3, projectId, Timestamp.from(sameDue), Timestamp.from(laterDue));
        jdbc.update("""
                INSERT INTO suggestion_result (
                    suggestion_id, project_id, jira_issue_key, outcome, countdown_state, countdown_from,
                    countdown_due_at
                ) VALUES (?, ?, 'ITSUP-DUE-SAME-2', 'WAITING_FOR_REPORTER', 'REMINDER_DUE', ?, ?)
                """, id2, projectId, Timestamp.from(sameDue), Timestamp.from(sameDue));
        jdbc.update("""
                INSERT INTO suggestion_result (
                    suggestion_id, project_id, jira_issue_key, outcome, countdown_state, countdown_from,
                    countdown_due_at
                ) VALUES (?, ?, 'ITSUP-DUE-SAME-1', 'WAITING_FOR_REPORTER', 'REMINDER_DUE', ?, ?)
                """, id1, projectId, Timestamp.from(sameDue), Timestamp.from(sameDue));

        assertThat(repository.findDueCountdowns(now, PageRequest.of(0, 1)))
                .extracting(SuggestionResult::getId)
                .containsExactly(id1);
        assertThat(repository.findDueCountdownsAfter(now, sameDue, id1, PageRequest.of(0, 10)))
                .extracting(SuggestionResult::getId)
                .containsExactly(id2, id3);
        assertThat(repository.findDueCountdownsAfter(now, sameDue, id2, PageRequest.of(0, 10)))
                .extracting(SuggestionResult::getId)
                .containsExactly(id3);
        assertThat(repository.findDueCountdownsAfter(now, laterDue, id3, PageRequest.of(0, 10)))
                .isEmpty();
    }

    @Test
    void keepsAHeldRowOutOfTheDueListUntilRetryAt_BUG_457() {
        Instant commentedAt = Instant.parse("2026-12-14T01:00:00Z");
        Instant dueAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant now = Instant.parse("2026-12-14T02:05:00Z");
        Instant retryAt = now.plus(Duration.ofMinutes(15));

        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), commentedAt);
        repository.startCountdown(saved.getId(), dueAt);

        assertThat(repository.recordAttemptAndHoldUntil(saved.getId(), retryAt)).isEqualTo(1);

        assertThat(repository.findDueCountdowns(now, PageRequest.of(0, 50))).isEmpty();
        assertThat(repository.findDueCountdowns(now.plus(Duration.ofMinutes(16)), PageRequest.of(0, 50)))
                .extracting(SuggestionResult::getId)
                .containsExactly(saved.getId());
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getCountdownAttempts()).isEqualTo(1);
            assertThat(result.getCountdownClaimedUntil()).isEqualTo(retryAt);
        });
    }

    @Test
    void marksClosedNoResponseOnceAndNeverOverwritesReporterAnswer_AC_018_2_row_93() {
        Instant claimedUntil = Instant.parse("2026-12-16T02:12:00Z");
        Instant closedAt = Instant.parse("2026-12-16T02:00:00Z");
        Instant answeredAt = Instant.parse("2026-12-16T01:59:00Z");

        jdbc.update("""
                UPDATE suggestion_result
                   SET outcome = 'WAITING_FOR_REPORTER',
                       countdown_state = 'CLOSE_DUE',
                       countdown_claimed_until = ?
                 WHERE suggestion_id = ?
                """, Timestamp.from(claimedUntil), saved.getId());

        assertThat(repository.markClosedNoResponse(saved.getId(), closedAt)).isEqualTo(1);
        assertThat(repository.markClosedNoResponse(saved.getId(), closedAt.plusSeconds(60)))
                .isZero();
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.CLOSED_NO_RESPONSE);
            assertThat(result.getClosedAt()).isEqualTo(closedAt);
            assertThat(result.getCountdownState()).isEqualTo("FINISHED");
            assertThat(result.getCountdownClaimedUntil()).isNull();
        });

        UUID solvedRowId = jdbc.queryForObject("""
                INSERT INTO suggestion_result (
                    project_id, jira_issue_key, outcome, countdown_state, closed_at
                ) VALUES (?, 'ITSUP-SOLVED', 'SOLVED_AUTOMATICALLY', 'STOPPED', ?)
                RETURNING suggestion_id
                """, UUID.class, projectId, Timestamp.from(answeredAt));

        assertThat(repository.markClosedNoResponse(solvedRowId, closedAt)).isZero();
        assertThat(repository.findById(solvedRowId)).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.SOLVED_AUTOMATICALLY);
            assertThat(result.getClosedAt()).isEqualTo(answeredAt);
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
        });
    }

    @Test
    void storesTheCloseTimeOfASolvedIssueAPersonClosedOnce_AC_017_10() {
        Instant closedAt = Instant.parse("2027-01-01T08:00:00Z");
        assertThat(repository.markSolvedIssueClosed(saved.getId(), closedAt)).isZero();

        jdbc.update(
                "UPDATE suggestion_result SET outcome = 'SOLVED_AUTOMATICALLY' WHERE suggestion_id = ?", saved.getId());
        assertThat(repository.markSolvedIssueClosed(saved.getId(), closedAt)).isEqualTo(1);
        assertThat(repository.markSolvedIssueClosed(saved.getId(), closedAt.plusSeconds(60)))
                .isZero();
        assertThat(repository.findById(saved.getId()).orElseThrow().getClosedAt())
                .isEqualTo(closedAt);
    }

    @Test
    void marksRemindedOnceWhileReminderDueAndWaitingForReporter_AC_018_1() {
        Instant commentedAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant reminderDue = Instant.parse("2026-12-14T10:00:00Z");
        Instant closeDue = Instant.parse("2026-12-16T08:00:00Z");

        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), commentedAt);
        repository.startCountdown(saved.getId(), reminderDue);
        repository.claimCountdown(saved.getId(), "REMINDER_DUE", reminderDue, reminderDue.plus(Duration.ofMinutes(12)));
        Instant retryAt = reminderDue.plus(Duration.ofMinutes(15));
        repository.recordAttemptAndHoldUntil(saved.getId(), retryAt);
        Instant afterRetry = retryAt.plusSeconds(1);
        repository.claimCountdown(saved.getId(), "REMINDER_DUE", afterRetry, afterRetry.plus(Duration.ofMinutes(12)));

        assertThat(repository.markReminded(saved.getId(), reminderDue, "comment-101", closeDue))
                .isEqualTo(1);
        assertThat(repository.markReminded(saved.getId(), reminderDue.plusSeconds(60), "comment-102", closeDue))
                .isZero();

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getCountdownState()).isEqualTo("CLOSE_DUE");
            assertThat(result.getRemindedAt()).isEqualTo(reminderDue);
            assertThat(result.getReminderCommentId()).isEqualTo("comment-101");
            assertThat(result.getCountdownDueAt()).isEqualTo(closeDue);
            assertThat(result.getCountdownAttempts()).isZero();
            assertThat(result.getCountdownClaimedUntil()).isNull();
        });

        // A row whose outcome already left WAITING_FOR_REPORTER must not advance to CLOSE_DUE.
        SuggestionResult answered = repository.saveAndFlush(
                new SuggestionResult(projectId, "ITSUP-2", "Answered before reminder", "Details.", Instant.now()));
        repository.updateOutcome(answered.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(answered.getId(), commentedAt);
        repository.startCountdown(answered.getId(), reminderDue);
        repository.updateOutcome(answered.getId(), IssueOutcome.SOLVED_AUTOMATICALLY);

        assertThat(repository.markReminded(answered.getId(), reminderDue, null, closeDue))
                .isZero();
    }

    @Test
    void oneCallerHoldsTheDuplicateDecisionUntilItIsReleasedDecidedOrExpired_BUG_582() throws Exception {
        UUID id = saved.getId();
        Instant now = Instant.parse("2026-12-14T02:00:00Z");
        Instant until = now.plusSeconds(120);

        CyclicBarrier together = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> {
                together.await(10, TimeUnit.SECONDS);
                return repository.claimDuplicateDecision(id, now, until);
            });
            Future<Integer> second = pool.submit(() -> {
                together.await(10, TimeUnit.SECONDS);
                return repository.claimDuplicateDecision(id, now, until);
            });
            assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(repository.claimDuplicateDecision(id, until, until.plusSeconds(120)))
                .isZero();

        // A server that stopped in the middle does not block the issue for good.
        Instant afterExpiry = until.plusSeconds(1);
        assertThat(repository.claimDuplicateDecision(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isEqualTo(1);

        repository.releaseDuplicateClaim(id);
        assertThat(repository.claimDuplicateDecision(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isEqualTo(1);

        assertThat(repository.claimDuplicateDismissal(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isZero();

        // A stored dismissal refuses a confirmation, but may be repeated by one caller at a time.
        repository.markDuplicateDismissed(id);
        repository.releaseDuplicateClaim(id);
        assertThat(repository.claimDuplicateDecision(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isZero();
        assertThat(repository.claimDuplicateDismissal(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isEqualTo(1);
        assertThat(repository.claimDuplicateDismissal(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isZero();

        repository.markDuplicateConfirmed(id);
        repository.releaseDuplicateClaim(id);
        assertThat(repository.claimDuplicateDismissal(id, afterExpiry, afterExpiry.plusSeconds(120)))
                .isZero();
    }

    @Test
    void findsWaitingIssuesWhoseCommentsAreDueForALookLongestUnreadFirst_AC_018_4() {
        Instant now = Instant.parse("2026-12-14T02:00:00Z");
        PageRequest page = PageRequest.of(0, 50);
        SuggestionResult running =
                repository.saveAndFlush(new SuggestionResult(projectId, "ITSUP-2", "Wifi drops", "Needs reset.", now));
        for (SuggestionResult row : List.of(saved, running)) {
            repository.updateOutcome(row.getId(), IssueOutcome.WAITING_FOR_REPORTER);
            repository.markCountdownPending(row.getId(), now);
        }
        Instant dueAt = now.plus(Duration.ofHours(8));
        repository.startCountdown(running.getId(), dueAt);

        assertThat(repository.claimCommentCheck(saved.getId(), now, now.plus(Duration.ofMinutes(25))))
                .isEqualTo(1);
        assertThat(repository.claimCommentCheck(saved.getId(), now, now.plus(Duration.ofMinutes(25))))
                .isZero();
        assertThat(repository.findCommentChecks(now, page))
                .extracting(SuggestionResult::getId)
                .containsExactly(running.getId());

        // Never looked at comes before looked at long ago, also once its own step is due.
        Instant later = now.plus(Duration.ofMinutes(30));
        assertThat(repository.findCommentChecks(later, page))
                .extracting(SuggestionResult::getId)
                .containsExactly(running.getId(), saved.getId());
        assertThat(repository.findCommentChecks(dueAt.plusSeconds(1), page))
                .extracting(SuggestionResult::getId)
                .containsExactly(running.getId(), saved.getId());

        repository.updateOutcome(saved.getId(), IssueOutcome.HANDED_TO_PERSON);
        assertThat(repository.findCommentChecks(dueAt, page))
                .extracting(SuggestionResult::getId)
                .containsExactly(running.getId());
        assertThat(repository.claimCommentCheck(saved.getId(), dueAt, dueAt.plusSeconds(60)))
                .isZero();
    }

    @Test
    void resumeShiftsOnlyOnceForTwoTicks_AC_018_6() throws Exception {
        // Paused Mon 09:00 -> resumed Mon 13:00 Asia/Ho_Chi_Minh (+07:00): 4 working hours.
        Instant pausedAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant resumeAt = Instant.parse("2026-12-14T06:00:00Z");
        Instant originalDue = Instant.parse("2026-12-14T04:00:00Z"); // Mon 11:00 (+07:00)
        Instant originalFrom = Instant.parse("2026-12-14T01:30:00Z"); // Mon 08:30 (+07:00)
        WorkingHours workingHours = new WorkingHours() {
            @Override
            public WorkingHoursSettings current() {
                return WorkingHoursSettings.DEFAULT;
            }

            @Override
            public Instant plus(Instant from, Duration workingTime) {
                return WorkingTimeCalculator.plus(WorkingHoursSettings.DEFAULT, from, workingTime);
            }

            @Override
            public Duration between(Instant from, Instant to) {
                return WorkingTimeCalculator.between(WorkingHoursSettings.DEFAULT, from, to);
            }
        };
        Duration expectedShift = workingHours.between(pausedAt, resumeAt);
        Instant expectedDue = workingHours.plus(originalDue, expectedShift);
        Instant expectedFrom = workingHours.plus(originalFrom, expectedShift);

        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), pausedAt);
        repository.startCountdown(saved.getId(), originalDue);

        SuggestionResult pendingRow = repository.saveAndFlush(
                new SuggestionResult(projectId, "ITSUP-2", "Wifi drops", "Needs reset.", pausedAt));
        repository.updateOutcome(pendingRow.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(pendingRow.getId(), originalFrom);

        pauseRepository.saveAndFlush(new CountdownPause(null, pausedAt, pausedAt));

        JiraAccount account =
                new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
        TicketTrackerClient jira = mock(TicketTrackerClient.class);
        CyclicBarrier bothProbed = new CyclicBarrier(2);
        doAnswer(inv -> {
                    bothProbed.await(10, TimeUnit.SECONDS);
                    return "bot-account-id";
                })
                .when(jira)
                .selfAccountId(account);
        CountdownService countdown =
                CountdownTestFactory.withRealTransactions(applicationContext, workingHours, account, jira);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> countdown.tick(resumeAt));
            Future<?> second = pool.submit(() -> countdown.tick(resumeAt));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(pauseRepository.findBySingletonTrue()).hasValueSatisfying(cleared -> {
            assertThat(cleared.isPaused()).isFalse();
            assertThat(cleared.getSuspendedAt()).isNull();
            assertThat(cleared.getJiraLostAt()).isNull();
            assertThat(cleared.getPausedSince()).isNull();
        });
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getCountdownDueAt()).isEqualTo(expectedDue));
        assertThat(repository.findById(pendingRow.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getCountdownFrom()).isEqualTo(expectedFrom));
    }

    @Test
    void anAnswerStopsTheCountdownWhileItsHandOverWaitsForJira_AC_017_2_BUG_503() {
        Instant commentedAt = Instant.parse("2026-12-14T01:00:00Z");
        Instant dueAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant now = Instant.parse("2026-12-14T02:05:00Z");
        Instant claimUntil = now.plus(Duration.ofMinutes(12));
        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), commentedAt);
        repository.startCountdown(saved.getId(), dueAt);
        assertThat(repository.claimCountdown(saved.getId(), "REMINDER_DUE", now, claimUntil))
                .isEqualTo(1);

        assertThat(repository.recordAnswer(saved.getId(), "NO", now)).isEqualTo(1);

        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getOutcome()).isEqualTo(IssueOutcome.WAITING_FOR_REPORTER);
            assertThat(result.getCountdownState()).isEqualTo("STOPPED");
            assertThat(result.getCountdownClaimedUntil()).isNull();
        });
        assertThat(repository.findDueCountdowns(now, PageRequest.of(0, 50))).isEmpty();
        // The step that had claimed the row before the answer can neither remind nor close.
        assertThat(repository.markReminded(saved.getId(), now, "10001", claimUntil))
                .isZero();
        assertThat(repository.markClosedNoResponse(saved.getId(), now)).isZero();

        // A row answered before this fix still has its countdown running: it is not claimed either.
        jdbc.update(
                "UPDATE suggestion_result SET countdown_state = 'CLOSE_DUE' WHERE suggestion_id = ?", saved.getId());
        assertThat(repository.claimCountdown(saved.getId(), "CLOSE_DUE", now, claimUntil))
                .isZero();
    }

    @Test
    void anAnswerWithNoCountdownStartsNone_BUG_503() {
        assertThat(repository.recordAnswer(saved.getId(), "YES", Instant.parse("2026-12-14T02:05:00Z")))
                .isEqualTo(1);
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getCountdownState()).isNull());
    }

    @Test
    void claimSkipsAnAnsweredRow_row_86() {
        Instant commentedAt = Instant.parse("2026-12-14T01:00:00Z");
        Instant dueAt = Instant.parse("2026-12-14T02:00:00Z");
        Instant now = Instant.parse("2026-12-14T02:05:00Z");
        Instant claimUntil = now.plus(Duration.ofMinutes(12));

        repository.updateOutcome(saved.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(saved.getId(), commentedAt);
        repository.startCountdown(saved.getId(), dueAt);

        assertThat(repository.findDueCountdowns(now, PageRequest.of(0, 50)))
                .extracting(SuggestionResult::getId)
                .containsExactly(saved.getId());

        // Row answered between select and claim: even while countdown_state is still REMINDER_DUE, claim refuses it.
        repository.updateOutcome(saved.getId(), IssueOutcome.SOLVED_AUTOMATICALLY);
        assertThat(repository.claimCountdown(saved.getId(), "REMINDER_DUE", now, claimUntil))
                .isZero();
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getCountdownClaimedUntil()).isNull());

        // Row shifted past now between select and claim: claim also refuses it.
        SuggestionResult shifted = repository.saveAndFlush(
                new SuggestionResult(projectId, "ITSUP-SHIFTED", "Printer offline", "Restarted.", commentedAt));
        repository.updateOutcome(shifted.getId(), IssueOutcome.WAITING_FOR_REPORTER);
        repository.markCountdownPending(shifted.getId(), commentedAt);
        repository.startCountdown(shifted.getId(), dueAt);
        assertThat(repository.findDueCountdowns(now, PageRequest.of(0, 50)))
                .extracting(SuggestionResult::getId)
                .contains(shifted.getId());

        repository.shiftDueAt(shifted.getId(), now.plus(Duration.ofHours(1)));
        assertThat(repository.claimCountdown(shifted.getId(), "REMINDER_DUE", now, claimUntil))
                .isZero();
        assertThat(repository.findById(shifted.getId()))
                .hasValueSatisfying(
                        result -> assertThat(result.getCountdownClaimedUntil()).isNull());
    }

    @Test
    void pagesPendingCountdownsByIdCursorWithProjection_AC_018_3() {
        Instant base = Instant.parse("2026-12-14T02:00:00Z");
        Instant dueAt = base.plus(Duration.ofHours(8));
        SuggestionResult second =
                repository.saveAndFlush(new SuggestionResult(projectId, "ITSUP-2", "Summary 2", "Desc 2", base));
        SuggestionResult third =
                repository.saveAndFlush(new SuggestionResult(projectId, "ITSUP-3", "Summary 3", "Desc 3", base));
        for (SuggestionResult row : List.of(saved, second, third)) {
            repository.updateOutcome(row.getId(), IssueOutcome.WAITING_FOR_REPORTER);
            repository.markCountdownPending(row.getId(), base);
        }

        List<PendingCountdown> firstPage = repository.findPendingCountdowns(PageRequest.of(0, 2));
        assertThat(firstPage).hasSize(2).allSatisfy(row -> {
            assertThat(row.getId()).isNotNull();
            assertThat(row.getProjectId()).isEqualTo(projectId);
            assertThat(row.getJiraIssueKey()).startsWith("ITSUP-");
            assertThat(row.getOutcome()).isEqualTo(IssueOutcome.WAITING_FOR_REPORTER);
            assertThat(row.getCountdownFrom()).isEqualTo(base);
        });

        // Start the first page's rows so they leave PENDING mid-scan; the id cursor must still reach the 3rd row.
        for (PendingCountdown row : firstPage) {
            assertThat(repository.startCountdown(row.getId(), dueAt)).isEqualTo(1);
        }
        UUID lastId = firstPage.get(firstPage.size() - 1).getId();
        List<PendingCountdown> secondPage = repository.findPendingCountdownsAfter(lastId, PageRequest.of(0, 2));
        assertThat(secondPage).singleElement().satisfies(row -> {
            assertThat(row.getId())
                    .isNotIn(firstPage.get(0).getId(), firstPage.get(1).getId());
            assertThat(row.getProjectId()).isEqualTo(projectId);
            assertThat(row.getOutcome()).isEqualTo(IssueOutcome.WAITING_FOR_REPORTER);
            assertThat(row.getCountdownFrom()).isEqualTo(base);
        });

        List<RunningCountdown> running = repository.findRunningCountdowns();
        assertThat(running).hasSize(3);
        assertThat(running)
                .filteredOn(r -> "REMINDER_DUE".equals(r.getCountdownState()))
                .hasSize(2)
                .allSatisfy(r -> assertThat(r.getCountdownDueAt()).isEqualTo(dueAt));
        assertThat(running)
                .filteredOn(r -> "PENDING".equals(r.getCountdownState()))
                .singleElement()
                .satisfies(r -> assertThat(r.getCountdownFrom()).isEqualTo(base));
    }

    @Test
    void changeset075PreservesExistingSuggestionRowsWithNullOutcome_AC_021_6() throws Exception {
        String dbName = "tracker_075_upgrade_it";
        try (Connection admin = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
                Statement stmt = admin.createStatement()) {
            stmt.execute("DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
            stmt.execute("CREATE DATABASE " + dbName);
        }
        String upgradeUrl = "jdbc:postgresql://" + DB.getHost() + ":" + DB.getMappedPort(5432) + "/" + dbName;
        try {
            var upgradeSource = new DriverManagerDataSource(upgradeUrl, DB.getUsername(), DB.getPassword());
            var upgradeJdbc = new JdbcTemplate(upgradeSource);
            try (Connection connection = upgradeSource.getConnection();
                    var liquibase = new Liquibase(
                            "db/changelog/db.changelog-master.xml",
                            new ClassLoaderResourceAccessor(),
                            new JdbcConnection(connection))) {
                var pending = liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression());
                int before075 = 0;
                for (var change : pending) {
                    if (change.getId().equals("075-tracker-issue-assist")) {
                        break;
                    }
                    before075++;
                }
                assertThat(before075).isPositive();
                liquibase.update(before075, new Contexts(), new LabelExpression());

                long dept = upgradeJdbc.queryForObject(
                        "INSERT INTO department (name) VALUES ('IT') RETURNING department_id", Long.class);
                UUID proj = upgradeJdbc.queryForObject(
                        "INSERT INTO project (department_id, jira_project_key) VALUES (?, 'ITSUP') RETURNING public_id",
                        UUID.class,
                        dept);
                UUID existingId = upgradeJdbc.queryForObject("""
                        INSERT INTO suggestion_result (project_id, jira_issue_key, suggested_solution, issue_summary)
                        VALUES (?, 'ITSUP-OLD', 'Restart VPN', 'VPN drops')
                        RETURNING suggestion_id
                        """, UUID.class, proj);

                liquibase.update(new Contexts(), new LabelExpression());

                Map<String, Object> kept = upgradeJdbc.queryForMap("""
                        SELECT suggestion_id, project_id, jira_issue_key, suggested_solution, issue_summary,
                               outcome, resolver_id, countdown_state, countdown_attempts, confidence
                          FROM suggestion_result WHERE suggestion_id = ?
                        """, existingId);
                assertThat(kept.get("jira_issue_key")).isEqualTo("ITSUP-OLD");
                assertThat(kept.get("suggested_solution")).isEqualTo("Restart VPN");
                assertThat(kept.get("issue_summary")).isEqualTo("VPN drops");
                assertThat(kept.get("outcome")).isNull();
                assertThat(kept.get("resolver_id")).isNull();
                assertThat(kept.get("countdown_state")).isNull();
                assertThat(kept.get("countdown_attempts")).isEqualTo(0);
                assertThat(kept.get("confidence")).isNull();
            }
        } finally {
            try (Connection admin = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
                    Statement stmt = admin.createStatement()) {
                stmt.execute("DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
            }
        }
    }

    @Test
    void changeset087KeepsStoredYesAndNoAnswersAndAddsTheNewColumns_AC_017_1() throws Exception {
        String dbName = "tracker_087_upgrade_it";
        try (Connection admin = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
                Statement stmt = admin.createStatement()) {
            stmt.execute("DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
            stmt.execute("CREATE DATABASE " + dbName);
        }
        String upgradeUrl = "jdbc:postgresql://" + DB.getHost() + ":" + DB.getMappedPort(5432) + "/" + dbName;
        try {
            var upgradeSource = new DriverManagerDataSource(upgradeUrl, DB.getUsername(), DB.getPassword());
            var upgradeJdbc = new JdbcTemplate(upgradeSource);
            try (Connection connection = upgradeSource.getConnection();
                    var liquibase = new Liquibase(
                            "db/changelog/db.changelog-master.xml",
                            new ClassLoaderResourceAccessor(),
                            new JdbcConnection(connection))) {
                var pending = liquibase.listUnrunChangeSets(new Contexts(), new LabelExpression());
                int before087 = 0;
                for (var change : pending) {
                    if (change.getId().equals("087-tracker-issue-answers")) {
                        break;
                    }
                    before087++;
                }
                assertThat(before087).isPositive().isLessThan(pending.size());
                liquibase.update(before087, new Contexts(), new LabelExpression());

                long dept = upgradeJdbc.queryForObject(
                        "INSERT INTO department (name) VALUES ('IT') RETURNING department_id", Long.class);
                UUID proj = upgradeJdbc.queryForObject(
                        "INSERT INTO project (department_id, jira_project_key) VALUES (?, 'ITSUP') RETURNING public_id",
                        UUID.class,
                        dept);
                upgradeJdbc.update("""
                        INSERT INTO suggestion_result (project_id, jira_issue_key, suggested_solution, reporter_answer)
                        VALUES (?, 'ITSUP-YES', 'Restart VPN', 'YES'), (?, 'ITSUP-NO', 'Restart VPN', 'NO')
                        """, proj, proj);

                liquibase.update(new Contexts(), new LabelExpression());

                List<Map<String, Object>> kept = upgradeJdbc.queryForList("""
                        SELECT jira_issue_key, reporter_answer, asked_before, reporter_email, best_ticket_scope,
                               answered_at, reason_at
                          FROM suggestion_result ORDER BY jira_issue_key
                        """);
                assertThat(kept).extracting(r -> r.get("reporter_answer")).containsExactly("NO", "YES");
                assertThat(kept).allSatisfy(r -> {
                    assertThat(r.get("asked_before")).isEqualTo(false);
                    assertThat(r.get("reporter_email")).isNull();
                    assertThat(r.get("best_ticket_scope")).isNull();
                    assertThat(r.get("answered_at")).isNull();
                    assertThat(r.get("reason_at")).isNull();
                });
                String toSolved = "UPDATE suggestion_result SET reporter_answer = 'SOLVED'";
                assertThatThrownBy(() -> upgradeJdbc.update(toSolved))
                        .isInstanceOf(DataIntegrityViolationException.class);
            }
        } finally {
            try (Connection admin = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
                    Statement stmt = admin.createStatement()) {
                stmt.execute("DROP DATABASE IF EXISTS " + dbName + " WITH (FORCE)");
            }
        }
    }

    @Test
    void storesEveryFieldOfTheNewShapeOnce_AC_011_4_AC_011_7() {
        UUID bestTicket = UUID.fromString("3a7c1e90-5b2d-4f6a-8c13-9e0d2b4f6a71");

        int changed = repository.fillSuggestion(
                "ITSUP-1",
                SOURCES,
                "Update the VPN client to 5.2.",
                new BigDecimal("0.877"),
                bestTicket,
                "DEPARTMENT",
                "COMPLEX",
                "POSSIBLE_DUPLICATE",
                "ITSUP-9",
                new BigDecimal("0.930"));
        int again = repository.fillSuggestion("ITSUP-1", "[]", "Something else.");

        assertThat(changed).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getSuggestedSolution()).isEqualTo("Update the VPN client to 5.2.");
            assertThat(result.getConfidence()).isEqualByComparingTo("0.877");
            assertThat(result.getBestTicketId()).isEqualTo(bestTicket);
            assertThat(result.getBestTicketScope()).isEqualTo("DEPARTMENT");
            assertThat(result.getClassification()).isEqualTo("COMPLEX");
            assertThat(result.getComplexReason()).isEqualTo("POSSIBLE_DUPLICATE");
            assertThat(result.getDuplicateIssueKey()).isEqualTo("ITSUP-9");
            assertThat(result.getDuplicateSimilarity()).isEqualByComparingTo("0.93");
            assertThat(result.getOutcome()).isNull();
            assertThat(result.getReporterAnswer()).isNull();
        });
    }

    @Test
    void storesAClassificationWithNoSuggestionAndNeverReplacesIt_AC_011_5() {
        int changed = repository.fillSuggestion(
                "ITSUP-1", "[]", null, new BigDecimal("0.310"), null, null, "COMPLEX", "BELOW_THRESHOLD", null, null);
        int again = repository.fillSuggestion("ITSUP-1", SOURCES, "Update the VPN client to 5.2.");

        assertThat(changed).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(row().get("suggested_solution")).isNull();
        assertThat(repository.findById(saved.getId()))
                .map(SuggestionResult::getClassification)
                .contains("COMPLEX");
    }

    @Test
    void recordsTheAnswerOnceAsYesOrNo_AC_017_1_AC_017_4() {
        Instant first = Instant.parse("2026-12-14T09:00:00Z");

        int changed = repository.recordAnswer(saved.getId(), AnswerKind.SOLVED.storedAnswer(), first);
        int again = repository.recordAnswer(
                saved.getId(), AnswerKind.NOT_SOLVED.storedAnswer(), Instant.parse("2026-12-14T09:05:00Z"));

        assertThat(changed).isEqualTo(1);
        assertThat(again).isZero();
        assertThat(row().get("reporter_answer")).isEqualTo("YES");
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(AnswerKind.fromStoredAnswer(result.getReporterAnswer())).contains(AnswerKind.SOLVED);
            assertThat(result.getAnsweredAt()).isEqualTo(first);
        });
    }

    @Test
    void marksTheReasonOnce_AC_017_3_E116() {
        Instant first = Instant.parse("2026-12-14T09:10:00Z");

        assertThat(repository.markReasonGiven(saved.getId(), first)).isEqualTo(1);
        assertThat(repository.markReasonGiven(saved.getId(), Instant.parse("2026-12-14T09:20:00Z")))
                .isZero();
        assertThat(repository.findById(saved.getId()))
                .map(SuggestionResult::getReasonAt)
                .contains(first);
    }

    @Test
    void storesTheReporterEmailOnceAndDefaultsAskedBeforeToFalse_AC_011_12() {
        assertThat(repository.storeReporterEmail(saved.getId(), "an@example.test"))
                .isEqualTo(1);
        assertThat(repository.storeReporterEmail(saved.getId(), "other@example.test"))
                .isZero();
        assertThat(repository.findById(saved.getId())).hasValueSatisfying(result -> {
            assertThat(result.getReporterEmail()).isEqualTo("an@example.test");
            assertThat(result.isAskedBefore()).isFalse();
            assertThat(result.getBestTicketScope()).isNull();
        });
    }

    @Test
    void findsTheIssueKeysOfAReporterEmailIgnoringCase_AC_011_12() {
        SuggestionResult other = repository.saveAndFlush(
                new SuggestionResult(projectId, "ITSUP-2", "Printer jam", "Tray 2.", Instant.now()));
        repository.saveAndFlush(new SuggestionResult(projectId, "ITSUP-3", "Wi-Fi", "Slow.", Instant.now()));
        repository.storeReporterEmail(saved.getId(), "An@Example.test");
        repository.storeReporterEmail(other.getId(), "an@example.test");

        assertThat(repository.findIssueKeysByReporterEmail("AN@example.TEST"))
                .containsExactlyInAnyOrder("ITSUP-1", "ITSUP-2");
        assertThat(repository.findIssueKeysByReporterEmail("someone@example.test"))
                .isEmpty();
    }

    private UUID insertUser(String email, String fullName) {
        return jdbc.queryForObject(
                "INSERT INTO app_user (email, full_name, status, created_at) VALUES (?, ?, 'ACTIVE', now()) RETURNING id",
                UUID.class,
                email,
                fullName);
    }

    private void insertEventWithId(UUID id, UUID suggestionId, String eventType, Instant occurredAt, String reason) {
        jdbc.update("""
                INSERT INTO issue_assist_event (
                    issue_assist_event_id, suggestion_id, event_type, occurred_at, actor_type, reason
                ) VALUES (?, ?, ?, ?, 'SYSTEM', ?)
                """, id, suggestionId, eventType, Timestamp.from(occurredAt), reason);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap("""
                SELECT sources_used::text AS sources, sources_used -> 0 ->> 'type' AS first_type,
                       suggested_solution, reporter_answer
                  FROM suggestion_result WHERE jira_issue_key = 'ITSUP-1'
                """);
    }
}
