package vn.tsolve.analytics.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.DepartmentOption;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Feedback;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Freshness;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Options;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectOption;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.ProjectRef;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.Rate;
import vn.tsolve.analytics.dto.KnowledgeDashboardResponse.TicketFeedback;

@Repository
public class DashboardRepository {
    private static final String TICKET_SCOPE_JOINS = """
            join (
                select project_id, public_id as ticket_project_id from project
                union all
                select project_id, lpad(to_hex(project_id), 32, '0')::uuid from project
                where public_id <> lpad(to_hex(project_id), 32, '0')::uuid
            ) pk on pk.ticket_project_id = t.project_id
            join project p on p.project_id = pk.project_id
            join department d on d.department_id = p.department_id
            """;
    private final NamedParameterJdbcTemplate jdbc;

    public DashboardRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Long> findUserDepartment(UUID userId) {
        return jdbc
                .query(
                        "select department_id from app_user where id = :id and department_id is not null",
                        Map.of("id", userId),
                        (row, index) -> row.getLong("department_id"))
                .stream()
                .findFirst();
    }

    public Set<Long> findManagedDepartments(UUID userId) {
        return Set.copyOf(jdbc.queryForList("""
                select distinct p.department_id
                from project_membership m join project p on p.public_id = m.project_id
                where m.user_id = :id and m.role_in_project = 'PROJECT_MANAGER' and p.status = 'ACTIVE'
                    and p.department_id is not null
                """, Map.of("id", userId), Long.class));
    }

    public Optional<Department> findDepartment(UUID publicId) {
        return jdbc
                .query(
                        "select department_id, public_id, name from department where public_id = :id",
                        Map.of("id", publicId),
                        (row, index) -> new Department(
                                row.getLong("department_id"),
                                row.getObject("public_id", UUID.class),
                                row.getString("name")))
                .stream()
                .findFirst();
    }

    public Optional<Project> findProject(UUID publicId) {
        return jdbc
                .query(
                        "select public_id, department_id from project where public_id = :id",
                        Map.of("id", publicId),
                        (row, index) ->
                                new Project(row.getObject("public_id", UUID.class), row.getLong("department_id")))
                .stream()
                .findFirst();
    }

    /** Null selects Admin options; department pks select all PM options regardless of status. */
    public Options findOptions(Set<Long> ownDepartments) {
        Map<String, ?> parameters = ownDepartments == null ? Map.of() : Map.of("departments", ownDepartments);
        String departmentFilter = ownDepartments == null ? "d.status = 'ACTIVE'" : "d.department_id in (:departments)";
        String projectFilter = (ownDepartments == null ? "p.status = 'ACTIVE' and " : "") + departmentFilter;
        var departments = jdbc.query(
                "select d.public_id, d.name from department d where " + departmentFilter
                        + " order by lower(d.name), d.department_id",
                parameters,
                (row, index) -> new DepartmentOption(row.getObject("public_id", UUID.class), row.getString("name")));
        var projects = jdbc.query(
                """
                select p.public_id, p.jira_project_key, d.public_id as department_public_id
                from project p join department d on d.department_id = p.department_id
                where
                """ + projectFilter + " order by lower(p.jira_project_key), p.project_id",
                parameters,
                (row, index) -> new ProjectOption(
                        row.getObject("public_id", UUID.class),
                        row.getString("jira_project_key"),
                        row.getObject("department_public_id", UUID.class)));
        return new Options(departments, projects);
    }

    /**
     * The values {@code ticket.project_id} may hold for the Projects of the scope: each Project's public id and its
     * legacy id. Resolved once per request so the ticket queries filter {@code t.project_id in (...)} on an index.
     */
    public List<UUID> findTicketProjectIds(Set<Long> departments, UUID projectId) {
        return jdbc
                .query(
                        "select public_id, lpad(to_hex(project_id), 32, '0')::uuid as legacy_id from project p where true"
                                + scopeFilter(departments, projectId),
                        scopeParameters(departments, projectId),
                        (row, index) ->
                                List.of(row.getObject("public_id", UUID.class), row.getObject("legacy_id", UUID.class)))
                .stream()
                .flatMap(List::stream)
                .distinct()
                .toList();
    }

    /** {@code ticketProjects} must not be empty. */
    public List<OutcomeCount> findOutcomeCounts(List<UUID> ticketProjects, Instant start, Instant end, ZoneId zone) {
        var parameters = periodParameters(start, end)
                .addValue("ticketProjects", ticketProjects)
                .addValue("zone", zone.getId());
        String filter = " and t.project_id in (:ticketProjects)";
        String decisions = """
                select (r.decided_at at time zone :zone)::date as day,
                    p.project_id, p.public_id, p.jira_project_key, r.decision
                from ticket_decision r join ticket t on t.ticket_id = r.ticket_id
                """
                + TICKET_SCOPE_JOINS
                + " where r.decided_at >= :start and r.decided_at < :end"
                + " and t.source in ('SOLUTION_FORM', 'UPDATE')"
                + " and r.decision in ('APPROVED', 'REJECTED', 'CHANGES_REQUESTED')"
                + filter;
        String imports = """
                select (t.created_at at time zone :zone)::date as day,
                    p.project_id, p.public_id, p.jira_project_key, 'APPROVED' as decision
                from ticket t
                """
                + TICKET_SCOPE_JOINS
                + " where t.source in ('JIRA_IMPORT', 'CSV', 'MANUAL')"
                + " and t.created_at >= :start and t.created_at < :end"
                + filter;
        return jdbc.query(
                """
                select day, public_id, jira_project_key,
                    count(*) filter (where decision = 'APPROVED') as approved,
                    count(*) filter (where decision = 'REJECTED') as rejected,
                    count(*) filter (where decision = 'CHANGES_REQUESTED') as changes_requested
                from (
                """ + decisions + " union all " + imports + """
                ) events
                group by day, project_id, public_id, jira_project_key
                order by lower(jira_project_key), project_id, day
                """,
                parameters,
                (row, index) -> new OutcomeCount(
                        row.getObject("day", LocalDate.class),
                        row.getObject("public_id", UUID.class),
                        row.getString("jira_project_key"),
                        row.getLong("approved"),
                        row.getLong("rejected"),
                        row.getLong("changes_requested")));
    }

    /** {@code ticketProjects} must not be empty. */
    public List<TicketStatusCount> findTicketStatusCounts(List<UUID> ticketProjects) {
        return jdbc.query(
                """
                select d.public_id, d.name, t.status, count(*) as total
                from ticket t
                """ + TICKET_SCOPE_JOINS + " where t.project_id in (:ticketProjects)" + """
                 group by d.department_id, d.public_id, d.name, t.status
                 order by lower(d.name), d.department_id, t.status
                """,
                Map.of("ticketProjects", ticketProjects),
                (row, index) -> new TicketStatusCount(
                        row.getObject("public_id", UUID.class),
                        row.getString("name"),
                        row.getString("status"),
                        row.getLong("total")));
    }

    /** {@code ticketProjects} must not be empty. */
    public Feedback findFeedback(List<UUID> ticketProjects, Instant start, Instant end) {
        var parameters = new MapSqlParameterSource("ticketProjects", ticketProjects)
                .addValue("start", Timestamp.from(start))
                .addValue("end", Timestamp.from(end));
        var rows = jdbc.query(
                """
                with rated as (
                    select t.public_id, t.title,
                        count(*) filter (where f.rating = 'HELPFUL') as helpful,
                        count(*) filter (where f.rating = 'NOT_HELPFUL') as not_helpful,
                        count(*) as total,
                        (count(*) filter (where f.rating = 'HELPFUL'))::numeric / count(*) as rate
                    from ticket_feedback f join ticket t on t.ticket_id = f.ticket_id
                """
                        + TICKET_SCOPE_JOINS
                        + " where f.updated_at >= :start and f.updated_at < :end and t.project_id in (:ticketProjects)"
                        + """
                    group by t.ticket_id, t.public_id, t.title
                ), ranked as (
                    select *,
                        row_number() over (order by rate desc, total desc, title, public_id) as top_rank,
                        sum(helpful) over () as all_helpful,
                        sum(not_helpful) over () as all_not_helpful,
                        sum(helpful) over () / sum(total) over () as all_rate
                    from rated
                ), lowest as (
                    select public_id,
                        row_number() over (order by rate asc, total desc, title, public_id) as lowest_rank
                    from ranked where top_rank > 5
                )
                select ranked.*, lowest.lowest_rank from ranked left join lowest using (public_id)
                where top_rank <= 5 or lowest_rank <= 5 order by top_rank
                """,
                parameters,
                (row, index) -> new RankedFeedback(
                        new TicketFeedback(
                                row.getObject("public_id", UUID.class),
                                row.getString("title"),
                                row.getLong("helpful"),
                                row.getLong("not_helpful"),
                                row.getDouble("rate")),
                        row.getLong("top_rank"),
                        row.getLong("lowest_rank"),
                        row.getLong("all_helpful"),
                        row.getLong("all_not_helpful"),
                        row.getDouble("all_rate")));
        if (rows.isEmpty()) {
            return new Feedback(0, 0, null, List.of(), List.of());
        }
        var totals = rows.getFirst();
        var topRated = rows.stream()
                .filter(row -> row.topRank() <= 5)
                .map(RankedFeedback::ticket)
                .toList();
        var lowestRated = rows.stream()
                .filter(row -> row.topRank() > 5 && row.lowestRank() <= 5)
                .sorted(Comparator.comparingLong(RankedFeedback::lowestRank))
                .map(RankedFeedback::ticket)
                .toList();
        return new Feedback(totals.helpful(), totals.notHelpful(), totals.rate(), topRated, lowestRated);
    }

    public List<ProjectRef> findAssistProjects(Set<Long> departments, UUID projectId) {
        return jdbc.query(
                "select p.public_id, p.jira_project_key from project p where true" + scopeFilter(departments, projectId)
                        + " order by lower(p.jira_project_key), p.project_id",
                scopeParameters(departments, projectId),
                (row, index) ->
                        new ProjectRef(row.getObject("public_id", UUID.class), row.getString("jira_project_key")));
    }

    public Set<UUID> findDepartmentPublicIds(Set<Long> departments) {
        return Set.copyOf(jdbc.queryForList(
                "select public_id from department where department_id in (:departments)",
                Map.of("departments", departments),
                UUID.class));
    }

    public List<AutomaticComments> findAutomaticComments(List<UUID> projects, Instant start, Instant end) {
        return jdbc.query(
                """
                with automatic_comment as (
                    select s.project_id, s.reporter_answer,
                        coalesce(s.outcome, case s.reporter_answer
                            when 'YES' then 'SOLVED_AUTOMATICALLY'
                            when 'NO' then 'HANDED_TO_PERSON'
                            else 'WAITING_FOR_REPORTER' end) as outcome
                    from suggestion_result s
                    cross join lateral (
                        select min(e.occurred_at) as first_commented_at
                        from issue_assist_event e
                        where e.suggestion_id = s.suggestion_id and e.event_type = 'COMMENTED'
                    ) comment_event
                    where s.project_id in (:projects)
                      and s.outcome is distinct from 'NO_SUGGESTION'
                      and coalesce(comment_event.first_commented_at, s.commented_at) >= :start
                      and coalesce(comment_event.first_commented_at, s.commented_at) < :end
                )
                select project_id, count(*) as total,
                    count(*) filter (where outcome = 'SOLVED_AUTOMATICALLY') as solved,
                    count(*) filter (where outcome = 'CLOSED_NO_RESPONSE') as closed,
                    count(*) filter (where outcome in ('HANDED_TO_PERSON', 'REOPENED')) as handed,
                    count(*) filter (where outcome = 'WAITING_FOR_REPORTER') as waiting,
                    count(*) filter (where reporter_answer = 'YES' and outcome not in ('REOPENED', 'CLOSED_NO_RESPONSE'))
                        as accurate,
                    count(*) filter (where reporter_answer in ('YES', 'NO') and outcome <> 'CLOSED_NO_RESPONSE')
                        as answered
                from automatic_comment
                group by project_id
                """,
                periodParameters(start, end).addValue("projects", projects),
                (row, index) -> new AutomaticComments(
                        row.getObject("project_id", UUID.class),
                        row.getLong("total"),
                        row.getLong("solved"),
                        row.getLong("closed"),
                        row.getLong("handed"),
                        row.getLong("waiting"),
                        row.getLong("accurate"),
                        row.getLong("answered")));
    }

    public Rate findAssistCoverage(List<UUID> projects, Instant start, Instant end) {
        return jdbc.queryForObject(
                """
                select count(*) filter (where classification = 'SIMPLE') as simple, count(*) as total
                from suggestion_result
                where project_id in (:projects) and created_at >= :start and created_at < :end
                  and (classification = 'COMPLEX' and complex_reason = 'ASSIST_OFF') is not true
                """,
                periodParameters(start, end).addValue("projects", projects),
                (row, index) -> Rate.of(row.getLong("simple"), row.getLong("total")));
    }

    public List<ResolvedIssue> findResolvedIssues(List<UUID> projects, Instant start, Instant end) {
        return jdbc.query(
                """
                select i.issue_key, i.published_project_id as project_id, i.published_created_at as created_at,
                    i.published_resolved_at as resolved_at, s.outcome, s.best_ticket_id
                from dashboard_issue i
                left join suggestion_result s on s.jira_issue_key = i.issue_key and s.project_id = i.published_project_id
                where i.published_project_id in (:projects)
                  and i.published_resolved_at >= :start and i.published_resolved_at < :end
                """,
                periodParameters(start, end).addValue("projects", projects),
                (row, index) -> new ResolvedIssue(
                        row.getString("issue_key"), row.getObject("project_id", UUID.class),
                        row.getTimestamp("created_at").toInstant(),
                                row.getTimestamp("resolved_at").toInstant(),
                        row.getString("outcome"), row.getObject("best_ticket_id", UUID.class)));
    }

    public Optional<LocalDate> findCountedThrough() {
        return Optional.ofNullable(
                jdbc.queryForObject("select max(day) from dashboard_chatbot_day", Map.of(), LocalDate.class));
    }

    public Rate findDeflection(Set<Long> departments, LocalDate from, LocalDate to) {
        return jdbc.queryForObject(
                """
                select coalesce(sum(deflected), 0) as deflected, coalesce(sum(conversations), 0) as conversations
                from dashboard_chatbot_day where day between :from and :to
                """ + (departments == null ? "" : " and department_id in (:departments)"),
                new MapSqlParameterSource("departments", departments)
                        .addValue("from", from)
                        .addValue("to", to),
                (row, index) -> Rate.of(row.getLong("deflected"), row.getLong("conversations")));
    }

    public Freshness findFreshness() {
        return jdbc.queryForObject("""
                select max(started_at) filter (where succeeded) as last_success_at,
                    coalesce((select not succeeded from dashboard_job_run where project_id is null
                        order by started_at desc, dashboard_job_run_id desc limit 1), false) as last_run_failed
                from dashboard_job_run where project_id is null
                """, Map.of(), (row, index) -> {
            Timestamp lastSuccess = row.getTimestamp("last_success_at");
            return new Freshness(
                    lastSuccess == null ? null : lastSuccess.toInstant(), row.getBoolean("last_run_failed"));
        });
    }

    static MapSqlParameterSource periodParameters(Instant start, Instant end) {
        return new MapSqlParameterSource("start", Timestamp.from(start)).addValue("end", Timestamp.from(end));
    }

    public record AutomaticComments(
            UUID projectId,
            long total,
            long solved,
            long closed,
            long handed,
            long waiting,
            long accurate,
            long answered) {}

    public record ResolvedIssue(
            String issueKey,
            UUID projectId,
            Instant createdAt,
            Instant resolvedAt,
            String outcome,
            UUID bestTicketId) {}

    private record RankedFeedback(
            TicketFeedback ticket, long topRank, long lowestRank, long helpful, long notHelpful, double rate) {}

    private String scopeFilter(Set<Long> departments, UUID projectId) {
        return (departments == null ? "" : " and p.department_id in (:departments)")
                + (projectId == null ? "" : " and p.public_id = :projectId");
    }

    private MapSqlParameterSource scopeParameters(Set<Long> departments, UUID projectId) {
        return new MapSqlParameterSource().addValue("departments", departments).addValue("projectId", projectId);
    }

    public record OutcomeCount(
            LocalDate date, UUID projectId, String name, long approved, long rejected, long changesRequested) {}

    public record TicketStatusCount(UUID departmentId, String name, String status, long count) {}

    public record Department(long id, UUID publicId, String name) {}

    public record Project(UUID publicId, long departmentId) {}
}
