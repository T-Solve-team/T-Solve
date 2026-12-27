package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Freshness;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Rate;
import vn.tsolve.analytics.repository.DashboardReadModelRepository;
import vn.tsolve.analytics.repository.DashboardRepository;
import vn.tsolve.analytics.service.impl.DashboardReadModelServiceImpl;
import vn.tsolve.analytics.service.port.TrackerIssueHistory;
import vn.tsolve.analytics.service.port.TrackerIssueHistory.Issue;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.UserDepartmentFixtures;

@ExtendWith(OutputCaptureExtension.class)
class DashboardReadModelIT {
    private static final Instant FIRST_RUN = Instant.parse("2026-11-07T16:00:00Z");
    private static final Instant NEXT_RUN = FIRST_RUN.plusSeconds(86400);
    private static final Instant THIRD_RUN = NEXT_RUN.plusSeconds(86400);
    private static final Instant FIRST_QUESTION = Instant.parse("2026-11-02T01:00:00Z");
    private static final Instant LAST_QUESTION = Instant.parse("2026-11-02T04:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 2);
    private static HikariDataSource dataSource;
    private static JdbcTemplate jdbc;
    private static NamedParameterJdbcTemplate namedJdbc;
    private static DashboardRepository dashboard;

    private final TrackerIssueHistory tracker = mock(TrackerIssueHistory.class);
    private final String suffix = UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    private final String appKey = "APP" + suffix;
    private final String opsKey = "OPS" + suffix;
    private final String pausedKey = "PAUSED" + suffix;
    private long department;
    private UUID project;

    @BeforeAll
    static void migrateSharedDatabase() throws Exception {
        dataSource = (HikariDataSource) TwoTenantDatabases.emptyDatabase("dashboard_read_model_it");
        var liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/changelog/db.changelog-master.xml");
        liquibase.afterPropertiesSet();
        jdbc = new JdbcTemplate(dataSource);
        namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        dashboard = new DashboardRepository(namedJdbc);
    }

    @AfterAll
    static void closePool() {
        if (dataSource != null) {
            dataSource.close();
        }
    }

    @BeforeEach
    void seed() {
        jdbc.update("delete from dashboard_job_run");
        jdbc.update("delete from dashboard_chatbot_day");
        jdbc.update("delete from dashboard_issue");
        jdbc.update("delete from chat_message");
        jdbc.update("delete from chat_session");
        jdbc.update("delete from chatbot_answer");
        department = department();
        project = project(appKey, "ACTIVE");
        project(pausedKey, "REMOVED");
    }

    @AfterEach
    void removeTestProjects() {
        String testProjects = "select public_id from project where department_id = ?";
        jdbc.update("delete from dashboard_issue where project_id in (" + testProjects + ")", department);
        jdbc.update("delete from dashboard_job_run where project_id in (" + testProjects + ")", department);
        jdbc.update("delete from chatbot_answer where project_id in (" + testProjects + ")", department);
        jdbc.update("delete from project where department_id = ?", department);
    }

    @Test
    void persistsIssuesAndDayWatermarkAndReplacesTheSameIssueAfterReopen_AC_007_2_BUG_511() {
        when(tracker.issues(eq(appKey), any()))
                .thenReturn(List.of(
                        new Issue(appKey + "-1", FIRST_QUESTION, LAST_QUESTION, "done", null, "test-reporter")));
        run(FIRST_RUN);
        verify(tracker, never()).issues(eq(pausedKey), any());
        assertThat(jdbc.queryForObject(
                        "select status from project where jira_project_key = ?", String.class, pausedKey))
                .isEqualTo("REMOVED");
        assertThat(dashboard.findFreshness()).isEqualTo(new Freshness(FIRST_RUN, false));
        assertThat(dashboard.findCountedThrough()).hasValue(LocalDate.of(2026, 11, 4));
        assertThat(dashboard.findResolvedIssues(List.of(project), FIRST_QUESTION, FIRST_RUN))
                .hasSize(1);
        assertThat(jdbc.queryForObject("select reporter_account_id from dashboard_issue", String.class))
                .isEqualTo("test-reporter");

        when(tracker.issues(appKey, FIRST_RUN))
                .thenReturn(List.of(new Issue(
                        appKey + "-1", FIRST_QUESTION, LAST_QUESTION, "in-progress", NEXT_RUN, "test-reporter")));
        run(NEXT_RUN);
        verify(tracker).issues(appKey, FIRST_RUN);
        assertThat(jdbc.queryForObject("select count(*) from dashboard_issue", Long.class))
                .isEqualTo(1);
        assertThat(dashboard.findResolvedIssues(List.of(project), FIRST_QUESTION, NEXT_RUN))
                .isEmpty();
        assertThat(dashboard.findCountedThrough()).hasValue(LocalDate.of(2026, 11, 5));
    }

    @Test
    void countsQualifyingWebChatsAndChecksTheReportersWindowFromTheirLastQuestion_AC_007_6() {
        UUID linked = user(department);
        UUID unlinked = user(department);
        jdbc.update(
                "insert into jira_account_links (tracker_account_id, account_id, linked_at) values (?, ?, now())",
                "linked-reporter",
                linked);
        UUID reported = session(linked);
        message(reported, linked, FIRST_QUESTION, "ANSWERED", "HELPFUL");
        message(reported, linked, LAST_QUESTION, "NO_SOURCE", null);
        message(session(unlinked), unlinked, FIRST_QUESTION, "NO_SOURCE", "HELPFUL");
        message(session(unlinked), unlinked, FIRST_QUESTION, "ANSWERED", null);
        message(session(unlinked), unlinked, FIRST_QUESTION, "GREETING", null);
        when(tracker.issues(eq(appKey), any()))
                .thenReturn(List.of(
                        new Issue(
                                appKey + "-1",
                                LAST_QUESTION.plusSeconds(3 * 86400),
                                null,
                                "in-progress",
                                null,
                                "linked-reporter"),
                        new Issue(appKey + "-2", LAST_QUESTION, null, "in-progress", null, "someone-else")));

        run(FIRST_RUN);

        assertThat(dashboard.findDeflection(DAY, DAY)).isEqualTo(Rate.of(1, 3));
    }

    @Test
    void storesOneRowWithoutADepartmentPerDayAndSumsTheEarlierRowsPerDepartment_AC_007_7() {
        UUID user = user(department);
        message(session(user), user, FIRST_QUESTION, "ANSWERED", "HELPFUL");
        jdbc.update("""
                insert into chatbot_answer (source, project_id, question, outcome, answer_text, created_at)
                values ('JIRA_APP', ?, 'Jira question', 'NO_SOURCE', '', ?)
                """, project, Timestamp.from(FIRST_QUESTION));

        run(FIRST_RUN);

        assertThat(dashboard.findDeflection(DAY, DAY)).isEqualTo(Rate.of(1, 1));
        assertThat(jdbc.queryForObject(
                        "select count(*) from dashboard_chatbot_day where department_id is not null", Long.class))
                .isZero();
        // A day counted before KAN-676 has one row per Department.
        jdbc.update(
                "insert into dashboard_chatbot_day (day, department_id, conversations, deflected) values (?, ?, 4, 1)",
                DAY.minusDays(1),
                department);
        assertThat(dashboard.findDeflection(DAY.minusDays(1), DAY)).isEqualTo(Rate.of(2, 5));
        jdbc.update("delete from chat_session");
        jdbc.update("delete from chatbot_answer");
        run(NEXT_RUN);
        assertThat(dashboard.findDeflection(DAY, DAY)).isEqualTo(Rate.of(1, 1));
    }

    @Test
    void keepsFailedProjectRowsAndPublishesOnlyCompleteRefreshes_AC_007_8() {
        UUID other = project(opsKey, "ACTIVE");
        when(tracker.issues(eq(appKey), any()))
                .thenReturn(List.of(new Issue(appKey + "-1", FIRST_QUESTION, LAST_QUESTION, "done", null, null)));
        when(tracker.issues(eq(opsKey), any()))
                .thenReturn(List.of(new Issue(opsKey + "-1", FIRST_QUESTION, LAST_QUESTION, "done", null, null)));
        run(FIRST_RUN);

        when(tracker.issues(appKey, FIRST_RUN)).thenThrow(new IllegalStateException("bad page"));
        when(tracker.issues(opsKey, FIRST_RUN))
                .thenReturn(
                        List.of(new Issue(opsKey + "-1", FIRST_QUESTION, LAST_QUESTION, "in-progress", null, null)));
        run(NEXT_RUN);

        assertThat(dashboard.findFreshness()).isEqualTo(new Freshness(FIRST_RUN, true));
        assertThat(dashboard.findResolvedIssues(List.of(project, other), FIRST_QUESTION, NEXT_RUN))
                .extracting(DashboardRepository.ResolvedIssue::projectId)
                .containsExactlyInAnyOrder(project, other);
        assertThat(jdbc.queryForObject(
                        "select resolved_at from dashboard_issue where issue_key = ?", Timestamp.class, opsKey + "-1"))
                .isNull();
        assertThat(dashboard.findCountedThrough()).hasValue(LocalDate.of(2026, 11, 4));
        doReturn(List.of()).when(tracker).issues(appKey, FIRST_RUN);
        when(tracker.issues(opsKey, NEXT_RUN)).thenReturn(List.of());
        run(THIRD_RUN);
        verify(tracker, times(2)).issues(appKey, FIRST_RUN);
        verify(tracker).issues(opsKey, NEXT_RUN);
        assertThat(dashboard.findFreshness()).isEqualTo(new Freshness(THIRD_RUN, false));
        assertThat(dashboard.findResolvedIssues(List.of(project, other), FIRST_QUESTION, THIRD_RUN))
                .extracting(DashboardRepository.ResolvedIssue::projectId)
                .containsExactly(project);
    }

    @Test
    void rollsBackIssueWritesAndDayCountsOnWholeRunFailure_AC_007_8() {
        when(tracker.issues(eq(appKey), any()))
                .thenReturn(List.of(new Issue(appKey + "-1", FIRST_QUESTION, LAST_QUESTION, "done", null, null)));
        var broken = new DashboardReadModelRepository(namedJdbc) {
            @Override
            public void countChatbotDay(LocalDate day, Instant start, Instant end) {
                super.countChatbotDay(day, start, end);
                throw new IllegalStateException("day-write failure");
            }
        };
        assertThatThrownBy(() -> service(FIRST_RUN, broken).refresh()).isInstanceOf(IllegalStateException.class);
        assertThat(dashboard.findResolvedIssues(List.of(project), FIRST_QUESTION, FIRST_RUN))
                .isEmpty();
        assertThat(dashboard.findCountedThrough()).isEmpty();
        assertThat(dashboard.findFreshness()).isEqualTo(new Freshness(null, true));
        assertThat(jdbc.queryForObject(
                        "select count(*) from dashboard_job_run where project_id is not null", Long.class))
                .isZero();
    }

    @Test
    void storesOnlyReadModelFieldsAndLogsNoReporterOrJiraBody_AC_007_9(CapturedOutput output) {
        when(tracker.issues(eq(appKey), any()))
                .thenReturn(List.of(
                        new Issue(appKey + "-1", FIRST_QUESTION, null, "in-progress", null, "private-reporter-value")));
        run(FIRST_RUN);
        when(tracker.issues(appKey, FIRST_RUN))
                .thenThrow(new RestClientResponseException(
                        "private Jira question", 503, "private status", null, null, null));
        run(NEXT_RUN);
        assertThat(output.getAll())
                .contains("Dashboard Project " + appKey + " failed with HTTP 503")
                .doesNotContain("private-reporter-value", "private Jira question", "private status");
        var columns = jdbc.queryForList("""
                select column_name from information_schema.columns
                where table_name in ('dashboard_issue', 'dashboard_chatbot_day', 'dashboard_job_run')
                """, String.class);
        assertThat(columns).doesNotContain("question", "answer_text", "title", "description", "workspace_id");
    }

    private void run(Instant start) {
        service(start, new DashboardReadModelRepository(namedJdbc)).refresh();
    }

    private DashboardReadModelServiceImpl service(Instant start, DashboardReadModelRepository repository) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("tracker", tracker);
        return new DashboardReadModelServiceImpl(
                repository,
                DashboardTestPorts.from(beans),
                Clock.fixed(start, ZoneOffset.UTC),
                new DataSourceTransactionManager(dataSource));
    }

    private long department() {
        return jdbc.queryForObject(
                "insert into department (name) values (?) returning department_id",
                Long.class,
                UUID.randomUUID().toString());
    }

    private UUID project(String key, String status) {
        return jdbc.queryForObject("""
                insert into project (department_id, jira_project_key, status) values (?, ?, ?)
                returning public_id
                """, UUID.class, department, key, status);
    }

    private UUID user(long owner) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, ?, 'Test User', 'ACTIVE', now())
                """, id, id + "@example.test");
        UserDepartmentFixtures.setByKey(jdbc, id, owner);
        return id;
    }

    private UUID session(UUID user) {
        return jdbc.queryForObject(
                """
                insert into chat_session (user_id, title, started_at, last_message_at)
                values (?, 'Test chat', ?, ?) returning chat_session_id
                """, UUID.class, user, Timestamp.from(FIRST_QUESTION), Timestamp.from(LAST_QUESTION));
    }

    private void message(UUID session, UUID user, Instant at, String outcome, String rating) {
        Timestamp time = Timestamp.from(at);
        UUID answer = jdbc.queryForObject("""
                insert into chatbot_answer (user_id, question, outcome, answer_text, created_at, rating, rated_at)
                values (?, 'Test question', ?, 'Test answer', ?, ?, ?) returning chatbot_answer_id
                """, UUID.class, user, outcome, time, rating, rating == null ? null : time);
        jdbc.update("""
                insert into chat_message (chat_session_id, chatbot_answer_id, question, outcome, answer_text, citations, created_at)
                values (?, ?, 'Test question', ?, 'Test answer', '[]'::jsonb, ?)
                """, session, answer, outcome, time);
    }
}
