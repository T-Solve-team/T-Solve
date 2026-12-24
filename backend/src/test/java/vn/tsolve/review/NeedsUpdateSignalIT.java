package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.review.service.NeedsUpdateSignalService;
import vn.tsolve.review.service.NeedsUpdateThresholds;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.review.service.impl.NeedsUpdateSignalListener;
import vn.tsolve.review.service.impl.NeedsUpdateSignalServiceImpl;
import vn.tsolve.search.feedback.dto.TicketFeedbackRequest;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;
import vn.tsolve.search.feedback.service.TicketFeedbackService;
import vn.tsolve.search.feedback.service.impl.TicketFeedbackServiceImpl;
import vn.tsolve.search.scope.service.VisibleScope;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.service.impl.TicketOpenAccessImpl;
import vn.tsolve.ticket.service.impl.TicketReportServiceImpl;
import vn.tsolve.ticket.service.impl.TicketTransitions;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
    TwoTenantDatabases.class,
    NeedsUpdateDefaults.class,
    NeedsUpdateSignalServiceImpl.class,
    NeedsUpdateSignalListener.class,
    TicketReportServiceImpl.class,
    TicketOpenAccessImpl.class,
    TicketTransitions.class,
    TicketFeedbackServiceImpl.class,
    NeedsUpdateSignalIT.TestConfig.class
})
class NeedsUpdateSignalIT {

    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");

    @Autowired
    private TenantScope workspace;

    @Autowired
    private NeedsUpdateSignalService signalService;

    @Autowired
    private TriggerHelper trigger;

    @Autowired
    private TicketFeedbackService feedback;

    @Autowired
    private TestPorts ports;

    @Autowired
    private AfterCommitProbe afterCommit;

    private final List<UUID> createdTickets = new ArrayList<>();
    private final List<UUID> createdUsers = new ArrayList<>();

    @BeforeEach
    void reset() {
        ports.reset();
        afterCommit.moved.clear();
    }

    @AfterEach
    void cleanUp() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        for (UUID ticketId : createdTickets) {
            db.update("delete from ticket_feedback where ticket_id = ?", ticketId);
            db.update("delete from ticket_decision where ticket_id = ?", ticketId);
            db.update("delete from ticket_report where ticket_id = ?", ticketId);
            db.update("delete from ticket where ticket_id = ?", ticketId);
        }
        createdTickets.clear();
        for (UUID userId : createdUsers) {
            db.update("delete from app_user where id = ?", userId);
        }
        createdUsers.clear();
    }

    @Test
    void movesPublishedTicketOnLowHelpfulRateAndIgnoresOldRatings_AC_017_1_AC_017_3_E9() {
        UUID ticketId = ticket("PUBLISHED");
        UUID reviewerId = user();
        Instant stillRightAt = NOW.minus(Duration.ofDays(5));

        // 5 NOT_HELPFUL ratings before STILL_RIGHT must not count.
        UUID firstRater = null;
        for (int i = 0; i < 5; i++) {
            UUID rater = user();
            if (firstRater == null) {
                firstRater = rater;
            }
            rating(ticketId, rater, "NOT_HELPFUL", stillRightAt.minus(Duration.ofHours(i + 1)));
        }
        stillRightDecision(ticketId, reviewerId, stillRightAt);

        inAcme(() -> trigger.publishRating(ticketId));
        assertThat(status(ticketId)).isEqualTo("PUBLISHED");
        assertThat(needsUpdateDecisions(ticketId)).isEmpty();

        // 4 NOT_HELPFUL ratings after STILL_RIGHT: still below minRatings (5).
        for (int i = 0; i < 4; i++) {
            rating(ticketId, user(), "NOT_HELPFUL", stillRightAt.plus(Duration.ofHours(i + 1)));
        }
        inAcme(() -> trigger.publishRating(ticketId));
        assertThat(status(ticketId)).isEqualTo("PUBLISHED");

        // Changing an older rating updates its updated_at after STILL_RIGHT; adding one more HELPFUL makes 2 of 6.
        TwoTenantDatabases.tenantA()
                .update(
                        "update ticket_feedback set rating = 'HELPFUL', updated_at = ? where ticket_id = ? and user_id = ?",
                        Timestamp.from(stillRightAt.plus(Duration.ofHours(10))),
                        ticketId,
                        firstRater);
        UUID sixthRater = user();
        inAcme(() -> trigger.recordRatingAndPublish(
                ticketId, sixthRater, "HELPFUL", stillRightAt.plus(Duration.ofHours(11))));

        assertThat(status(ticketId)).isEqualTo("NEEDS_UPDATE");
        assertThat(needsUpdateDecisions(ticketId)).singleElement().satisfies(row -> {
            assertThat(row.get("reviewer_id")).isNull();
            assertThat(row.get("reviewer")).isEqualTo("T-Solve");
            assertThat(row.get("decision")).isEqualTo("NEEDS_UPDATE");
            assertThat(row.get("feedback")).isEqualTo("Low helpful rate: 2 of 6");
        });
        assertThat(afterCommit.moved).singleElement().satisfies(ids -> assertThat(ids)
                .containsExactly(ticketId));
    }

    // Goes through the real feedback service: the listener once waited for an event nobody published.
    @Test
    void movesATicketThatPeopleRateNotHelpful_AC_017_1_BUG_589() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        long department = db.queryForObject(
                "insert into department (name) values (?) returning department_id",
                Long.class,
                "NU " + UUID.randomUUID());
        UUID project = db.queryForObject(
                "insert into project (department_id, jira_project_key) values (?, ?) returning public_id",
                UUID.class,
                department,
                "NU" + Math.abs(UUID.randomUUID().hashCode()));
        UUID ticketId = ticket("PUBLISHED");
        UUID publicId = db.queryForObject(
                "update ticket set project_id = ?, solution_scope = 'COMPANY' where ticket_id = ? returning public_id",
                UUID.class,
                project,
                ticketId);

        for (int i = 0; i < 5; i++) {
            assertThat(status(ticketId)).isEqualTo("PUBLISHED");
            var rater = new TSolveUser(user(), "rater@example.test", "Rater", Set.of(Role.TICKET_RESOLVER));
            inAcme(() -> feedback.give(rater, publicId, new TicketFeedbackRequest(false, null)));
        }

        assertThat(status(ticketId)).isEqualTo("NEEDS_UPDATE");
        assertThat(needsUpdateDecisions(ticketId)).singleElement().satisfies(row -> assertThat(row.get("feedback"))
                .isEqualTo("Low helpful rate: 0 of 5"));
    }

    @Test
    void movesPublishedTicketOnWrongMarksAndRespectsStillRightAndWindow_AC_017_2_AC_017_3_E9() {
        UUID ticketId = ticket("PUBLISHED");
        UUID reviewerId = user();
        Instant recentStillRight = NOW.minus(Duration.ofDays(5));
        stillRightDecision(ticketId, reviewerId, recentStillRight);

        AtomicReference<Instant> observedSince = new AtomicReference<>();
        ports.wrongMarksHandler = (id, since) -> {
            observedSince.set(since);
            return Set.of(UUID.randomUUID());
        };
        inAcme(() -> trigger.publishWrongMark(ticketId));
        assertThat(observedSince.get()).isEqualTo(recentStillRight);
        assertThat(status(ticketId)).isEqualTo("PUBLISHED");

        // Ticket whose last STILL_RIGHT is older than the 30-day window uses now - 30 days.
        UUID olderTicket = ticket("PUBLISHED");
        stillRightDecision(olderTicket, reviewerId, NOW.minus(Duration.ofDays(60)));
        ports.wrongMarksHandler = (id, since) -> {
            observedSince.set(since);
            return Set.of(UUID.randomUUID(), UUID.randomUUID());
        };
        inAcme(() -> trigger.publishWrongMark(olderTicket));

        assertThat(observedSince.get()).isEqualTo(NOW.minus(Duration.ofDays(30)));
        assertThat(status(olderTicket)).isEqualTo("NEEDS_UPDATE");
        assertThat(needsUpdateDecisions(olderTicket)).singleElement().satisfies(row -> {
            assertThat(row.get("reviewer_id")).isNull();
            assertThat(row.get("reviewer")).isEqualTo("T-Solve");
            assertThat(row.get("feedback")).isEqualTo("Marked wrong by 2 Resolvers in 30 days");
        });
        assertThat(afterCommit.moved).singleElement().satisfies(ids -> assertThat(ids)
                .containsExactly(olderTicket));
    }

    @Test
    void serialisesConcurrentRatingChecksToOneDecision_AC_017_3_E7() throws Exception {
        UUID ticketId = ticket("PUBLISHED");
        for (int i = 0; i < 2; i++) {
            rating(ticketId, user(), "HELPFUL", NOW.minus(Duration.ofHours(i + 1)));
        }
        for (int i = 0; i < 4; i++) {
            rating(ticketId, user(), "NOT_HELPFUL", NOW.minus(Duration.ofHours(i + 1)));
        }

        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                inAcme(() -> signalService.check(ticketId));
                return null;
            });
            var second = executor.submit(() -> {
                start.await();
                inAcme(() -> signalService.check(ticketId));
                return null;
            });
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        assertThat(status(ticketId)).isEqualTo("NEEDS_UPDATE");
        assertThat(needsUpdateDecisions(ticketId)).hasSize(1);
        assertThat(afterCommit.moved).hasSize(1);
    }

    @Test
    void keepsCommittedRatingWhenSignalCheckFailsAndLogsOnlyTicketUuid_AC_017_7_E8() {
        UUID ticketId = ticket("PUBLISHED");
        UUID rater = user();
        ports.thresholdsHandler = projectId -> {
            throw new IllegalStateException("sensitive-port-payload");
        };

        Logger logger = (Logger) LoggerFactory.getLogger(NeedsUpdateSignalListener.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            inAcme(() -> trigger.recordRatingAndPublish(ticketId, rater, "NOT_HELPFUL", NOW));
        } finally {
            logger.detachAppender(appender);
        }

        Integer savedRatings = TwoTenantDatabases.tenantA()
                .queryForObject(
                        "select count(*) from ticket_feedback where ticket_id = ? and user_id = ?",
                        Integer.class,
                        ticketId,
                        rater);
        assertThat(savedRatings).isEqualTo(1);
        assertThat(status(ticketId)).isEqualTo("PUBLISHED");
        assertThat(needsUpdateDecisions(ticketId)).isEmpty();
        assertThat(appender.list).singleElement().satisfies(entry -> {
            assertThat(entry.getFormattedMessage()).contains(ticketId.toString());
            assertThat(entry.getFormattedMessage()).doesNotContain("sensitive-port-payload");
            assertThat(entry.getThrowableProxy()).isNull();
        });
    }

    @Test
    void doesNotChangeNonPublishedTickets_AC_017_4_E11() {
        List<String> statuses = List.of("UNPUBLISHED", "NEEDS_UPDATE", "DRAFT", "PENDING_REVIEW");
        for (String initialStatus : statuses) {
            UUID ticketId = ticket(initialStatus);
            for (int i = 0; i < 5; i++) {
                rating(ticketId, user(), "NOT_HELPFUL", NOW.minus(Duration.ofHours(i + 1)));
            }
            inAcme(() -> trigger.publishRating(ticketId));

            assertThat(status(ticketId)).isEqualTo(initialStatus);
            assertThat(needsUpdateDecisions(ticketId)).isEmpty();
        }
    }

    private void inAcme(Runnable work) {
        workspace.runIn(TwoTenantDatabases.ACME, () -> {
            work.run();
            return null;
        });
    }

    private UUID ticket(String status) {
        UUID id = TwoTenantDatabases.tenantA()
                .queryForObject("""
                        insert into ticket (source_ticket_id, project_id, source, status, title, symptoms,
                                            root_cause, resolution_steps, scope)
                        values (?, ?, 'SOLUTION_FORM', ?, 'Needs update test', 'Symptom', 'Cause', 'Steps', 'Scope')
                        returning ticket_id
                        """, UUID.class, "NU-" + UUID.randomUUID(), UUID.randomUUID(), status);
        createdTickets.add(id);
        return id;
    }

    private UUID user() {
        UUID id = TwoTenantDatabases.tenantA()
                .queryForObject(
                        "insert into app_user (email, status, created_at) values (?, 'ACTIVE', now()) returning id",
                        UUID.class,
                        UUID.randomUUID() + "@example.test");
        createdUsers.add(id);
        return id;
    }

    private void rating(UUID ticketId, UUID userId, String rating, Instant updatedAt) {
        TwoTenantDatabases.tenantA()
                .update("""
                        insert into ticket_feedback (ticket_id, user_id, rating, channel, created_at, updated_at)
                        values (?, ?, ?, 'WEB', ?, ?)
                        """, ticketId, userId, rating, Timestamp.from(updatedAt), Timestamp.from(updatedAt));
    }

    private void stillRightDecision(UUID ticketId, UUID reviewerId, Instant decidedAt) {
        TwoTenantDatabases.tenantA().update("""
                        insert into ticket_decision (ticket_id, reviewer_id, decision, feedback, decided_at)
                        values (?, ?, 'STILL_RIGHT', 'Confirmed still accurate', ?)
                        """, ticketId, reviewerId, Timestamp.from(decidedAt));
    }

    private String status(UUID ticketId) {
        return TwoTenantDatabases.tenantA()
                .queryForObject("select status from ticket where ticket_id = ?", String.class, ticketId);
    }

    private List<Map<String, Object>> needsUpdateDecisions(UUID ticketId) {
        return TwoTenantDatabases.tenantA().queryForList("""
                        select reviewer_id, reviewer, decision, feedback
                        from ticket_decision
                        where ticket_id = ? and decision = 'NEEDS_UPDATE'
                        """, ticketId);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        TestPorts testPorts() {
            return new TestPorts();
        }

        @Bean
        NeedsUpdateThresholds needsUpdateThresholds(TestPorts ports) {
            return projectId -> ports.thresholdsHandler.apply(projectId);
        }

        @Bean
        SuggestionWrongMarks suggestionWrongMarks(TestPorts ports) {
            return (ticketId, since) -> ports.wrongMarksHandler.apply(ticketId, since);
        }

        @Bean
        ScopeAccessService scopeAccessService() {
            return mock(ScopeAccessService.class);
        }

        @Bean
        VisibleScope visibleScope() {
            VisibleScope scope = mock(VisibleScope.class);
            when(scope.of(any())).thenReturn(new VisibleScope.Scope(Set.of(), Set.of(), Set.of(), Optional.empty()));
            return scope;
        }

        @Bean
        ProjectRoles projectRoles() {
            return mock(ProjectRoles.class);
        }

        @Bean
        TriggerHelper triggerHelper(JdbcTemplate jdbc, ApplicationEventPublisher events) {
            return new TriggerHelper(jdbc, events);
        }

        @Bean
        AfterCommitProbe afterCommitProbe() {
            return new AfterCommitProbe();
        }
    }

    static class TestPorts {
        volatile Function<UUID, ProjectThresholds> thresholdsHandler = projectId -> ProjectThresholds.EMPTY;
        volatile BiFunction<UUID, Instant, Set<UUID>> wrongMarksHandler = (ticketId, since) -> Set.of();

        void reset() {
            thresholdsHandler = projectId -> ProjectThresholds.EMPTY;
            wrongMarksHandler = (ticketId, since) -> Set.of();
        }
    }

    static class TriggerHelper {
        private final JdbcTemplate jdbc;
        private final ApplicationEventPublisher events;

        TriggerHelper(JdbcTemplate jdbc, ApplicationEventPublisher events) {
            this.jdbc = jdbc;
            this.events = events;
        }

        @Transactional
        public void recordRatingAndPublish(UUID ticketId, UUID userId, String rating, Instant at) {
            jdbc.update("""
                    insert into ticket_feedback (ticket_id, user_id, rating, channel, created_at, updated_at)
                    values (?, ?, ?, 'WEB', ?, ?)
                    """, ticketId, userId, rating, Timestamp.from(at), Timestamp.from(at));
            events.publishEvent(new TicketFeedbackChangedEvent(ticketId));
        }

        @Transactional
        public void publishRating(UUID ticketId) {
            events.publishEvent(new TicketFeedbackChangedEvent(ticketId));
        }

        @Transactional
        public void publishWrongMark(UUID ticketId) {
            events.publishEvent(new SuggestionMarkedWrongEvent(ticketId));
        }
    }

    static class AfterCommitProbe {
        final List<List<UUID>> moved = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void on(TicketsNeedUpdateEvent event) {
            moved.add(List.copyOf(event.ticketIds()));
        }
    }
}
