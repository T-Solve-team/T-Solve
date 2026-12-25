package vn.tsolve.ticket.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.dto.TicketReviewView.ExpiredRow;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.QueueRow;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;

public interface TicketRepository extends JpaRepository<Ticket, UUID> {

    /**
     * The date {@code review_range} working days after {@code :today} (3 without a positive range), counting only the
     * ISO weekdays of {@code :weekdays}, for a Project aliased {@code p} (D-R8). Whole weeks are added at once and the
     * rest is found within the next seven days, so a large range costs nothing.
     */
    String REVIEW_DUE_DATE = """
            (select cast(:today as date) + 7 * ((r.days - 1) / r.per_week) + (
                        select step from generate_series(1, 7) step
                        where cast(extract(isodow from cast(:today as date) + step) as int)
                              = any(cast(string_to_array(:weekdays, ',') as int[]))
                        order by step offset (r.days - 1) % r.per_week limit 1)
               from (select case when p.review_range > 0 then p.review_range else 3 end as days,
                            cardinality(string_to_array(:weekdays, ',')) as per_week) r)
            """;

    /** The given Ticket IDs that already exist in any version — one query for a whole file (MSG31, AC-013.2). */
    @Query("select distinct t.ticketId from Ticket t where t.ticketId in :ticketIds")
    Set<String> findExistingTicketIds(@Param("ticketIds") Collection<String> ticketIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Ticket t where t.id in :ids or t.publicId in :ids order by t.id")
    List<Ticket> lockForReview(@Param("ids") Collection<UUID> ids);

    // Ticket Project ids use project.public_id (UUID); project.project_id remains a numeric storage key.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update ticket t
            set status = 'PENDING_REVIEW',
                review_due_date = """ + REVIEW_DUE_DATE + """
            , updated_at = :now
            from project p
            where p.public_id = t.project_id and t.ticket_id in (:ids) and t.status = 'EXPIRED'
            """, nativeQuery = true)
    int sendBack(
            @Param("ids") Collection<UUID> ids,
            @Param("today") LocalDate today,
            @Param("weekdays") String weekdays,
            @Param("now") Instant now);

    /** The Jira key of a Project, found by either form of the id a Ticket stores (BUG-213). */
    @Query(value = """
            select p.jira_project_key from project p
            where p.public_id = :projectId or lpad(to_hex(p.project_id), 32, '0')::uuid = :projectId
            """, nativeQuery = true)
    Optional<String> findProjectKey(@Param("projectId") UUID projectId);

    /** The Accounts that manage a Project, for the notifications addressed to its Project Managers. */
    @Query(value = """
            select m.user_id from project_membership m
            join project p on p.public_id = m.project_id
            where m.role_in_project = 'PROJECT_MANAGER'
              and (p.public_id = :projectId or lpad(to_hex(p.project_id), 32, '0')::uuid = :projectId)
            """, nativeQuery = true)
    List<UUID> findProjectManagerIds(@Param("projectId") UUID projectId);

    interface ProjectKeyRow {
        UUID getProjectId();

        String getProjectKey();
    }

    /** Jira keys of the given Projects, found by either form of the id a Ticket stores (BUG-213). */
    @Query(value = """
            select p.public_id as "projectId", p.jira_project_key as "projectKey"
            from project p
            where p.public_id in (:projectIds)
            union
            select lpad(to_hex(p.project_id), 32, '0')::uuid as "projectId", p.jira_project_key as "projectKey"
            from project p
            where lpad(to_hex(p.project_id), 32, '0')::uuid in (:projectIds)
            """, nativeQuery = true)
    List<ProjectKeyRow> findProjectKeys(@Param("projectIds") Collection<UUID> projectIds);

    interface ProjectManagerRow {
        UUID getProjectId();

        UUID getUserId();
    }

    /** Accounts that manage each given Project, found by either form of the id a Ticket stores. */
    @Query(value = """
            select p.public_id as "projectId", m.user_id as "userId"
            from project_membership m
            join project p on p.public_id = m.project_id
            where m.role_in_project = 'PROJECT_MANAGER'
              and p.public_id in (:projectIds)
            union
            select lpad(to_hex(p.project_id), 32, '0')::uuid as "projectId", m.user_id as "userId"
            from project_membership m
            join project p on p.public_id = m.project_id
            where m.role_in_project = 'PROJECT_MANAGER'
              and lpad(to_hex(p.project_id), 32, '0')::uuid in (:projectIds)
            """, nativeQuery = true)
    List<ProjectManagerRow> findProjectManagerIdsByProjectIds(@Param("projectIds") Collection<UUID> projectIds);

    /** Whether the Ticket already has an open new version: Draft, Pending review, Changes requested or Expired (D49). */
    @Query("""
            select count(t) > 0 from Ticket t
            where t.replacesTicketId = :id
              and t.status in (vn.tsolve.ticket.entity.TicketStatus.DRAFT,
                               vn.tsolve.ticket.entity.TicketStatus.PENDING_REVIEW,
                               vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED,
                               vn.tsolve.ticket.entity.TicketStatus.EXPIRED)
            """)
    boolean hasOpenVersion(@Param("id") UUID id);

    /** Whether the account writes this Ticket's open new version (D49), so it may still read the old one (AC-008.2). */
    @Query("""
            select count(t) > 0 from Ticket t
            where t.replacesTicketId = :id and t.writerId = :accountId
              and t.status in (vn.tsolve.ticket.entity.TicketStatus.DRAFT,
                               vn.tsolve.ticket.entity.TicketStatus.PENDING_REVIEW,
                               vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED,
                               vn.tsolve.ticket.entity.TicketStatus.EXPIRED)
            """)
    boolean isOpenVersionWriter(@Param("id") UUID id, @Param("accountId") UUID accountId);

    /** Highest version number already used by any Ticket with this Ticket ID, including Rejected rows (BUG-433). */
    @Query("select coalesce(max(t.version), 0) from Ticket t where t.ticketId = :ticketId")
    int findMaxVersionByTicketId(@Param("ticketId") String ticketId);

    /** Which of these Tickets have a Published or open newer version, so Re-publish must refuse them (D51). */
    @Query("""
            select distinct t.replacesTicketId from Ticket t
            where t.replacesTicketId in :ids
              and t.status in (vn.tsolve.ticket.entity.TicketStatus.PUBLISHED,
                               vn.tsolve.ticket.entity.TicketStatus.DRAFT,
                               vn.tsolve.ticket.entity.TicketStatus.PENDING_REVIEW,
                               vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED,
                               vn.tsolve.ticket.entity.TicketStatus.EXPIRED)
            """)
    Set<UUID> findIdsWithNewerVersion(@Param("ids") Collection<UUID> ids);

    /** Gives a submitted Draft the review due date of its Project, counted like a Solution Form submission (GBR-10). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update ticket t
               set review_due_date = """ + REVIEW_DUE_DATE + """
              from project p
             where p.public_id = t.project_id and t.ticket_id = :id
            """, nativeQuery = true)
    int setReviewDueDate(@Param("id") UUID id, @Param("today") LocalDate today, @Param("weekdays") String weekdays);

    @Query("select t from Ticket t where t.id = :id or t.publicId = :id")
    Optional<Ticket> findForReviewDetail(@Param("id") UUID id);

    /** Every version in this Ticket's chain, oldest first (STORY-013, AC-013.12). */
    @Query("""
            select t from Ticket t
            where t.ticketId = :ticketId and t.projectId = :projectId
            order by t.version asc, t.createdAt asc, t.id asc
            """)
    List<Ticket> findVersions(@Param("ticketId") String ticketId, @Param("projectId") UUID projectId);

    interface Placement {
        UUID getProjectPublicId();

        String getProjectKey();

        UUID getDepartmentId();

        String getDepartmentName();

        boolean getDepartmentActive();
    }

    @Query(value = """
            select p.public_id as "projectPublicId", p.jira_project_key as "projectKey",
                   d.public_id as "departmentId", d.name as "departmentName",
                   d.status = 'ACTIVE' as "departmentActive"
            from project p join department d on d.department_id = p.department_id
            where p.public_id = :projectId or lpad(to_hex(p.project_id), 32, '0')::uuid = :projectId
            """, nativeQuery = true)
    Optional<Placement> findPlacement(@Param("projectId") UUID projectId);

    /**
     * Whether the account holds the global PROJECT_MANAGER role and is PROJECT_MANAGER of the Project in
     * project_membership, whatever the membership's status (AC-008.2, BUG-312). A revoked global role loses the
     * Project too, even when the membership row is left behind.
     */
    @Query(value = """
            select exists (select 1 from project_membership m
                           where m.project_id = :projectId and m.user_id = :accountId
                             and m.role_in_project = 'PROJECT_MANAGER')
               and exists (select 1 from user_role r
                           where r.user_id = :accountId and r.role = 'PROJECT_MANAGER')
            """, nativeQuery = true)
    boolean isProjectManager(@Param("projectId") UUID projectId, @Param("accountId") UUID accountId);

    /**
     * Creates the Solution Form ticket of a Jira issue in Pending review (jira-app AC-004.1). writer_id and
     * review_due_date are not writable through the entity, so the row is inserted here; the due date follows the
     * send-back rule above (GBR-10), and the triggers of changesets 009 and 019 set the queue entry time and notify the
     * Review Queue. Returns no id when the Ticket ID already exists ({@code uq_ticket_ticket_id}, AC-004.3) or the
     * Project is not ACTIVE.
     */
    @Query(value = """
            insert into ticket (source_ticket_id, project_id, source, status, title, writer, writer_id,
                                symptoms, root_cause, resolution_steps, workaround, scope, solution_scope,
                                review_due_date)
            select :issueKey, p.public_id, 'SOLUTION_FORM', 'PENDING_REVIEW', :title, :writer, :writerId,
                   :symptoms, :rootCause, :resolutionSteps, :workaround, :scope, :solutionScope,
                   """ + REVIEW_DUE_DATE + """
            from project p
            where p.public_id = :projectId and p.status = 'ACTIVE'
              and not exists (select 1 from ticket t where t.source_ticket_id = :issueKey)
            on conflict (source_ticket_id, version) do nothing
            returning ticket_id
            """, nativeQuery = true)
    Optional<UUID> insertSolutionFormTicket(
            @Param("projectId") UUID projectId,
            @Param("issueKey") String issueKey,
            @Param("title") String title,
            @Param("writer") String writer,
            @Param("writerId") UUID writerId,
            @Param("symptoms") String symptoms,
            @Param("rootCause") String rootCause,
            @Param("resolutionSteps") String resolutionSteps,
            @Param("workaround") String workaround,
            @Param("scope") String scope,
            @Param("solutionScope") String solutionScope,
            @Param("today") LocalDate today,
            @Param("weekdays") String weekdays);

    /**
     * The Solution of the writer's Solution Form ticket of this issue while it is in Changes requested — the ticket the
     * writer may resubmit (jira-app AC-012.2).
     */
    @Query("""
            select new vn.tsolve.ticket.dto.SolutionSections(
                t.symptoms, t.rootCause, t.resolutionSteps, t.workaround, t.scope)
            from Ticket t
            where t.ticketId = :issueKey
              and t.source = vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM
              and t.writerId = :writerId
              and t.status = vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED
            """)
    Optional<SolutionSections> findResubmittableSections(
            @Param("issueKey") String issueKey, @Param("writerId") UUID writerId);

    /**
     * Puts the writer's Solution Form ticket in Changes requested back into Pending review with the new Solution and a
     * new due date counted like the insert above (jira-app AC-012.4, GBR-10); the trigger of changeset 009 sets the new
     * queue entry time because the status changes. Returns no id when the ticket is no longer resubmittable or its
     * Project is not ACTIVE, and then changes nothing (AC-012.5). It clears the change request comment, as
     * {@code Ticket.recordReviewFeedback} does for any outcome but Changes requested. The Solution scope only narrows to
     * PROJECT, never widens (AC-011.7).
     *
     * <p>Deliberate exception: this does not go through {@code TicketTransitions}. The status guard, the Project check
     * and the write must be one atomic UPDATE, so that two resubmits (or a resubmit and an expiry) cannot both win;
     * the one move it makes, Changes requested to Pending review, is allowed by {@code TicketStatus}.
     */
    @Query(value = """
            update ticket t
               set symptoms = :symptoms, root_cause = :rootCause, resolution_steps = :resolutionSteps,
                   workaround = :workaround, scope = :scope, status = 'PENDING_REVIEW',
                   solution_scope = case when :solutionScope = 'PROJECT' then 'PROJECT' else t.solution_scope end,
                   change_request_comment = null,
                   review_due_date = """ + REVIEW_DUE_DATE + """
            , updated_at = now()
              from project p
             where p.public_id = t.project_id and p.status = 'ACTIVE'
               and t.source_ticket_id = :issueKey and t.source = 'SOLUTION_FORM'
               and t.writer_id = :writerId and t.status = 'CHANGES_REQUESTED'
            returning t.ticket_id
            """, nativeQuery = true)
    Optional<UUID> resubmitSolutionFormTicket(
            @Param("issueKey") String issueKey,
            @Param("writerId") UUID writerId,
            @Param("symptoms") String symptoms,
            @Param("rootCause") String rootCause,
            @Param("resolutionSteps") String resolutionSteps,
            @Param("workaround") String workaround,
            @Param("scope") String scope,
            @Param("solutionScope") String solutionScope,
            @Param("today") LocalDate today,
            @Param("weekdays") String weekdays);

    /**
     * The Jira issues behind Solution Form and Jira-imported tickets with a version that is not restricted to its
     * Project yet (AC-011.8, AC-011.10).
     */
    @Query("""
            select distinct t.ticketId from Ticket t
            where t.solutionScope <> vn.tsolve.ticket.entity.SolutionScope.PROJECT
              and exists (select 1 from Ticket o
                          where o.ticketId = t.ticketId
                            and o.source in (vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM,
                                             vn.tsolve.ticket.entity.TicketSource.JIRA_IMPORT))
            order by t.ticketId
            """)
    List<String> findUnrestrictedJiraIssueKeys();

    /** Restricts every version of the issue's ticket to its Project, whatever its status or scope (AC-011.8). */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Ticket t set t.solutionScope = vn.tsolve.ticket.entity.SolutionScope.PROJECT
            where t.ticketId = :issueKey and t.solutionScope <> vn.tsolve.ticket.entity.SolutionScope.PROJECT
            """)
    int restrictToProject(@Param("issueKey") String issueKey);

    /**
     * The status of the issue's ticket: the newest version whose Ticket ID is this issue key and that is not a Draft,
     * whatever its source (jira-app AC-001.2, AC-008.2; T6; D44, D45; BUG-467).
     */
    @Query("""
            select t.status from Ticket t
            where t.ticketId = :issueKey
              and t.version = (select max(t2.version) from Ticket t2
                               where t2.ticketId = :issueKey
                                 and t2.status <> vn.tsolve.ticket.entity.TicketStatus.DRAFT)
            """)
    Optional<TicketStatus> findStatusByTicketId(@Param("issueKey") String issueKey);

    /** The Solution scope of the issue's ticket while it is Published (jira-app AC-008.10). */
    @Query("""
            select t.solutionScope from Ticket t
            where t.ticketId = :issueKey and t.status = vn.tsolve.ticket.entity.TicketStatus.PUBLISHED
              and t.version = (select max(t2.version) from Ticket t2
                               where t2.ticketId = :issueKey
                                 and t2.status <> vn.tsolve.ticket.entity.TicketStatus.DRAFT)
            """)
    Optional<SolutionScope> findPublishedScopeByTicketId(@Param("issueKey") String issueKey);

    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$QueueRow(
                t.id, t.ticketId, t.projectId, t.source, t.title, t.writer, t.reviewQueueEnteredAt, t.reviewDueDate,
                t.solutionScope, t.version, t.replacesTicketId, r.version)
            from Ticket t
            left join Ticket r on r.id = t.replacesTicketId
            where t.projectId in :projects and t.status = PENDING_REVIEW
                and t.source in (vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM,
                                 vn.tsolve.ticket.entity.TicketSource.UPDATE)
            """)
    List<QueueRow> findReviewQueue(@Param("projects") Collection<UUID> projectIds);

    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$ExpiredRow(
                t.id, t.ticketId, t.projectId, t.source, t.title, t.writer, t.reviewQueueEnteredAt, t.reviewDueDate,
                t.updatedAt, t.expiredAt, t.statusBeforeExpiry)
            from Ticket t
            where t.projectId in :projects and t.status = EXPIRED
                and t.source in (vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM,
                                 vn.tsolve.ticket.entity.TicketSource.UPDATE)
            """)
    List<ExpiredRow> findExpiredTickets(@Param("projects") Collection<UUID> projectIds);

    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$Feedback(d.reviewerId, d.feedback)
            from Ticket t, TicketDecision d
            where t.id = d.ticketId and t.projectId = :projectId and t.writerId = :writerId
                and t.ticketId = :issueKey
                and t.source in (vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM,
                                 vn.tsolve.ticket.entity.TicketSource.UPDATE)
                and t.status = CHANGES_REQUESTED
                and d.decision = 'CHANGES_REQUESTED'
            order by t.version desc, d.decidedAt desc, d.id desc
            """)
    List<Feedback> findJiraFeedback(
            @Param("projectId") UUID projectId,
            @Param("writerId") UUID writerId,
            @Param("issueKey") String issueKey,
            Pageable page);

    /** The Reject decisions of the writer's Rejected reviewed ticket of this issue, latest version first (AC-009.13). */
    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$Feedback(d.reviewerId, d.feedback)
            from Ticket t, TicketDecision d
            where t.id = d.ticketId and t.projectId = :projectId and t.writerId = :writerId
                and t.ticketId = :issueKey
                and t.source in (vn.tsolve.ticket.entity.TicketSource.SOLUTION_FORM,
                                 vn.tsolve.ticket.entity.TicketSource.UPDATE)
                and t.status = REJECTED
                and d.decision = 'REJECTED'
            order by t.version desc, d.decidedAt desc, d.id desc
            """)
    List<Feedback> findJiraRejection(
            @Param("projectId") UUID projectId,
            @Param("writerId") UUID writerId,
            @Param("issueKey") String issueKey,
            Pageable page);

    interface IssueTicketRow {
        UUID getId();

        TicketStatus getStatus();
    }

    /** The issue's ticket in this Project: its versions that are not Drafts, highest first (D44, D45; AC-009.13). */
    @Query("""
            select t.id as id, t.status as status from Ticket t
            where t.projectId = :projectId and t.ticketId = :issueKey
                and t.status <> vn.tsolve.ticket.entity.TicketStatus.DRAFT
            order by t.version desc
            """)
    List<IssueTicketRow> findIssueTickets(
            @Param("projectId") UUID projectId, @Param("issueKey") String issueKey, Pageable page);

    /** The NEEDS_UPDATE decisions of a Ticket, latest first; the actor is null for a signal (AC-009.13, AC-017.3). */
    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$Feedback(d.reviewerId, d.feedback)
            from TicketDecision d
            where d.ticketId = :ticketId and d.decision = 'NEEDS_UPDATE'
            order by d.decidedAt desc, d.id desc
            """)
    List<Feedback> findLatestNeedsUpdate(@Param("ticketId") UUID ticketId, Pageable page);

    /** The UNPUBLISH decisions of a Ticket, latest first (AC-009.13). */
    @Query("""
            select new vn.tsolve.ticket.dto.TicketReviewView$Feedback(d.reviewerId, d.feedback)
            from TicketDecision d
            where d.ticketId = :ticketId and d.decision = 'UNPUBLISH'
            order by d.decidedAt desc, d.id desc
            """)
    List<Feedback> findLatestUnpublish(@Param("ticketId") UUID ticketId, Pageable page);

    interface RatingCounts {
        long getTotal();

        long getHelpful();
    }

    /** Total and HELPFUL ratings of a Ticket recorded or updated after {@code since} (STORY-017, AC-017.1). */
    @Query(value = """
            select count(*) as total,
                   count(*) filter (where f.rating = 'HELPFUL') as helpful
            from ticket_feedback f
            where f.ticket_id = :ticketId and f.updated_at > :since
            """, nativeQuery = true)
    RatingCounts countRatingsAfter(@Param("ticketId") UUID ticketId, @Param("since") Instant since);

    /** Latest STILL_RIGHT decision time on a Ticket, or empty if never confirmed still right (STORY-017, D-R3). */
    @Query("""
            select max(d.decidedAt)
            from TicketDecision d
            where d.ticketId = :ticketId and d.decision = 'STILL_RIGHT'
            """)
    Optional<Instant> findLastStillRightAt(@Param("ticketId") UUID ticketId);

    /** Which of these Tickets have an open new version (Draft, Pending review, Changes requested or Expired). */
    @Query("""
            select distinct t.replacesTicketId from Ticket t
            where t.replacesTicketId in :ids
              and t.status in (vn.tsolve.ticket.entity.TicketStatus.DRAFT,
                               vn.tsolve.ticket.entity.TicketStatus.PENDING_REVIEW,
                               vn.tsolve.ticket.entity.TicketStatus.CHANGES_REQUESTED,
                               vn.tsolve.ticket.entity.TicketStatus.EXPIRED)
            """)
    Set<UUID> findIdsWithOpenVersion(@Param("ids") Collection<UUID> ids);

    interface NeedsUpdateRow {
        UUID getTicketId();

        String getSourceTicketId();

        int getVersion();

        String getTitle();

        UUID getProjectId();

        UUID getDepartmentId();

        String getDepartmentName();

        String getWriterName();

        Instant getEnteredNeedsUpdateAt();

        Instant getLastStillRightAt();

        long getReportCount();

        long getRatingCount();

        long getHelpfulCount();

        UUID getAssigneeId();

        String getAssigneeName();

        String getOpenVersionStatus();
    }

    /** NEEDS_UPDATE tickets of managed Projects with signals since the last STILL_RIGHT decision (STORY-018). */
    @Query(value = """
            select t.ticket_id as "ticketId",
                   t.source_ticket_id as "sourceTicketId",
                   t.version as "version",
                   t.title as "title",
                   t.project_id as "projectId",
                   d.public_id as "departmentId",
                   d.name as "departmentName",
                   t.writer as "writerName",
                   coalesce(
                       (select max(dec.decided_at)
                        from ticket_decision dec
                        where dec.ticket_id = t.ticket_id and dec.decision = 'NEEDS_UPDATE'),
                       t.updated_at,
                       t.created_at
                   ) as "enteredNeedsUpdateAt",
                   sr.last_still_right_at as "lastStillRightAt",
                   (select count(*)
                    from ticket_report r
                    where r.ticket_id = t.ticket_id
                      and r.reported_at > coalesce(sr.last_still_right_at, cast('-infinity' as timestamptz))
                   ) as "reportCount",
                   (select count(*)
                    from ticket_feedback f
                    where f.ticket_id = t.ticket_id
                      and f.updated_at > coalesce(sr.last_still_right_at, cast('-infinity' as timestamptz))
                   ) as "ratingCount",
                   (select count(*)
                    from ticket_feedback f
                    where f.ticket_id = t.ticket_id
                      and f.rating = 'HELPFUL'
                      and f.updated_at > coalesce(sr.last_still_right_at, cast('-infinity' as timestamptz))
                   ) as "helpfulCount",
                   t.update_assignee_id as "assigneeId",
                   coalesce(nullif(btrim(u.full_name), ''), u.email) as "assigneeName",
                   (select nv.status
                    from ticket nv
                    where nv.replaces_ticket_id = t.ticket_id
                      and nv.status in ('DRAFT', 'PENDING_REVIEW', 'CHANGES_REQUESTED', 'EXPIRED')
                    limit 1
                   ) as "openVersionStatus"
            from ticket t
            left join lateral (
                select max(dec.decided_at) as last_still_right_at
                from ticket_decision dec
                where dec.ticket_id = t.ticket_id and dec.decision = 'STILL_RIGHT'
            ) sr on true
            left join project p
                   on p.public_id = t.project_id
                   or lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id
            left join department d on d.department_id = p.department_id
            left join app_user u on u.id = t.update_assignee_id
            where t.project_id in (:projects)
              and t.status = 'NEEDS_UPDATE'
            """, nativeQuery = true)
    List<NeedsUpdateRow> findNeedsUpdateTickets(@Param("projects") Collection<UUID> projectIds);

    interface AssigneeAccountRow {
        UUID getId();

        String getFullName();

        String getEmail();
    }

    /** Active accounts holding TICKET_RESOLVER or PROJECT_MANAGER, ordered by display name (STORY-018, D-R6). */
    @Query(value = """
            select u.id as "id",
                   u.full_name as "fullName",
                   u.email as "email"
            from app_user u
            where u.status = 'ACTIVE'
              and exists (
                  select 1 from user_role r
                  where r.user_id = u.id
                    and r.role in ('TICKET_RESOLVER', 'PROJECT_MANAGER')
              )
            order by lower(coalesce(nullif(btrim(u.full_name), ''), u.email)), u.id
            """, nativeQuery = true)
    List<AssigneeAccountRow> findEligibleUpdateAssigneeAccounts();

    /**
     * Whether the account is ACTIVE in this Workspace and holds TICKET_RESOLVER or PROJECT_MANAGER. Two rules use it:
     * the Needs update assignee (D-R6) and who opens a COMPANY-scope Ticket (AC-008.1). Change it only if both
     * rules change.
     */
    @Query(value = """
            select exists (
                select 1 from app_user u
                where u.id = :accountId
                  and u.status = 'ACTIVE'
                  and exists (
                      select 1 from user_role r
                      where r.user_id = u.id
                        and r.role in ('TICKET_RESOLVER', 'PROJECT_MANAGER')
                  )
            )
            """, nativeQuery = true)
    boolean isActiveResolverOrManager(@Param("accountId") UUID accountId);
}
