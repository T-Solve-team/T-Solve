package vn.tsolve.analytics.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DashboardReadModelRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public DashboardReadModelRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ProjectCursor> findActiveProjects() {
        return jdbc.query("""
                select p.public_id, p.jira_project_key,
                    exists (select 1 from dashboard_issue i where i.project_id = p.public_id) as has_issues,
                    (select max(started_at) from dashboard_job_run r
                        where r.project_id = p.public_id and r.succeeded) as previous_success
                from project p where p.status = 'ACTIVE' order by p.public_id
                """, (row, index) -> {
            Timestamp previous = row.getTimestamp("previous_success");
            return new ProjectCursor(
                    row.getObject("public_id", UUID.class),
                    row.getString("jira_project_key"),
                    row.getBoolean("has_issues"),
                    previous == null ? null : previous.toInstant());
        });
    }

    public void lockRuns() {
        jdbc.getJdbcTemplate().execute("lock table dashboard_job_run in share row exclusive mode");
    }

    public boolean hasNewerRun(Instant startedAt) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from dashboard_job_run where project_id is null and started_at > :startedAt)",
                Map.of("startedAt", Timestamp.from(startedAt)),
                Boolean.class));
    }

    public void storeIssues(UUID projectId, List<IssueSnapshot> issues) {
        if (issues.isEmpty()) {
            return;
        }
        var rows = issues.stream()
                .map(snapshot -> new MapSqlParameterSource("project", projectId)
                        .addValue("issueKey", snapshot.issueKey())
                        .addValue("createdAt", Timestamp.from(snapshot.createdAt()))
                        .addValue(
                                "resolvedAt",
                                snapshot.resolvedAt() == null ? null : Timestamp.from(snapshot.resolvedAt()))
                        .addValue("reporter", snapshot.reporterAccountId()))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
                insert into dashboard_issue (issue_key, project_id, created_at, resolved_at, reporter_account_id)
                values (:issueKey, :project, :createdAt, :resolvedAt, :reporter)
                on conflict (issue_key) do update set
                    project_id = excluded.project_id, created_at = excluded.created_at,
                    resolved_at = excluded.resolved_at, reporter_account_id = excluded.reporter_account_id
                """, rows);
    }

    public Optional<LocalDate> findCountedThrough() {
        return Optional.ofNullable(
                jdbc.queryForObject("select max(day) from dashboard_chatbot_day", Map.of(), LocalDate.class));
    }

    public void publishIssues() {
        jdbc.update("""
                update dashboard_issue set published_project_id = project_id, published_created_at = created_at,
                    published_resolved_at = resolved_at
                where (published_project_id, published_created_at, published_resolved_at)
                    is distinct from (project_id, created_at, resolved_at)
                """, Map.of());
    }

    public void countChatbotDay(LocalDate day, Instant start, Instant end) {
        jdbc.update("""
                with questions as (
                    select cs.user_id, max(m.created_at) as last_question,
                        bool_or(a.rating = 'HELPFUL') as helpful
                    from chat_session cs
                    join chat_message m on m.chat_session_id = cs.chat_session_id
                    join chatbot_answer a on a.chatbot_answer_id = m.chatbot_answer_id
                    where cs.started_at < :end and cs.last_message_at >= :start
                      and a.outcome in ('ANSWERED', 'NO_SOURCE')
                    group by cs.chat_session_id
                    having min(m.created_at) >= :start and min(m.created_at) < :end
                ), counts as (
                    select u.department_id, count(*) as conversations,
                        count(*) filter (where q.helpful and not exists (
                            select 1 from dashboard_issue i
                            where i.reporter_account_id = l.tracker_account_id
                              and i.created_at > q.last_question
                              and i.created_at <= q.last_question + interval '72 hours'
                        )) as deflected
                    from questions q
                    join app_user u on u.id = q.user_id
                    left join jira_account_links l on l.account_id = q.user_id
                    group by u.department_id
                )
                insert into dashboard_chatbot_day (day, department_id, conversations, deflected)
                select :day, department_id, conversations, deflected from counts
                union all
                select :day, null, 0, 0 where not exists (select 1 from counts)
                on conflict (day, department_id) do nothing
                """, DashboardRepository.periodParameters(start, end).addValue("day", day));
    }

    public void recordRun(UUID projectId, Instant startedAt, boolean succeeded) {
        jdbc.update(
                "insert into dashboard_job_run (project_id, started_at, succeeded) values (:project, :startedAt, :succeeded)",
                new MapSqlParameterSource("project", projectId)
                        .addValue("startedAt", Timestamp.from(startedAt))
                        .addValue("succeeded", succeeded));
    }

    public record ProjectCursor(UUID projectId, String projectKey, boolean hasIssues, Instant previousSuccess) {}

    public record IssueSnapshot(String issueKey, Instant createdAt, Instant resolvedAt, String reporterAccountId) {}
}
