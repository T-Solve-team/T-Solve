package vn.tsolve.ticket.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.ticket.entity.TicketDecision;

public interface TicketDecisionRepository extends JpaRepository<TicketDecision, UUID> {

    String HISTORY_FROM = """
            from ticket_decision d
            join ticket t on t.ticket_id = d.ticket_id
            left join app_user u on u.id = d.reviewer_id
            where t.project_id in (:projectIds)
              and (t.source in ('SOLUTION_FORM', 'UPDATE') or d.decision in ('NEEDS_UPDATE', 'STILL_RIGHT'))
              and d.decision in (:decisions)
              and d.decided_at >= :fromInclusive
              and d.decided_at < :toExclusive
            """;

    String HISTORY_SELECT = """
            select d.ticket_decision_id as decisionId, t.ticket_id as ticketId, t.source_ticket_id as sourceTicketId,
                   t.title as title, t.project_id as projectId, d.decision as decision,
                   d.reviewer_id as actorId, coalesce(u.full_name, u.email, d.reviewer, 'T-Solve') as actorName,
                   t.writer as authorName, d.decided_at as decidedAt, d.feedback as feedback
            """;

    /** Review History, newest first; the decision id breaks ties so pages never overlap (STORY-011). */
    @Query(
            value = HISTORY_SELECT + HISTORY_FROM + " order by d.decided_at desc, d.ticket_decision_id desc",
            countQuery = "select count(*) " + HISTORY_FROM,
            nativeQuery = true)
    Page<HistoryRow> findHistoryNewestFirst(
            @Param("projectIds") Collection<UUID> projectIds,
            @Param("decisions") Collection<String> decisions,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            Pageable page);

    @Query(
            value = HISTORY_SELECT + HISTORY_FROM + " order by d.decided_at asc, d.ticket_decision_id asc",
            countQuery = "select count(*) " + HISTORY_FROM,
            nativeQuery = true)
    Page<HistoryRow> findHistoryOldestFirst(
            @Param("projectIds") Collection<UUID> projectIds,
            @Param("decisions") Collection<String> decisions,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            Pageable page);

    /** Who made the Ticket's newest decision of this kind: full name, else email, else the stored name (AC-013.18). */
    @Query(value = """
            select coalesce(nullif(btrim(u.full_name), ''), u.email, d.reviewer) from ticket_decision d
            left join app_user u on u.id = d.reviewer_id
            where d.ticket_id = :ticketId and d.decision = :decision
            order by d.decided_at desc, d.ticket_decision_id desc
            limit 1
            """, nativeQuery = true)
    Optional<String> findNewestDeciderName(@Param("ticketId") UUID ticketId, @Param("decision") String decision);

    /**
     * The feedback of the Ticket's newest decision when that decision is NEEDS_UPDATE, so a move that stored no
     * decision of its own (a rejected new version) never shows an older move's reason; empty otherwise.
     */
    @Query(value = """
            select d.feedback from ticket_decision d
            where d.ticket_id = :ticketId and d.decision = 'NEEDS_UPDATE'
              and not exists (select 1 from ticket_decision n where n.ticket_id = d.ticket_id
                              and (n.decided_at > d.decided_at
                                   or (n.decided_at = d.decided_at and n.ticket_decision_id > d.ticket_decision_id)))
            """, nativeQuery = true)
    Optional<String> findNewestNeedsUpdateReason(@Param("ticketId") UUID ticketId);

    interface NeedsUpdateReasonRow {
        UUID getTicketId();

        String getFeedback();
    }

    /**
     * The feedback of each given Ticket's newest decision when that decision is NEEDS_UPDATE, so a move that stored no
     * decision of its own never shows an older move's reason; Tickets without one are omitted.
     */
    @Query(value = """
            select d.ticket_id as "ticketId", d.feedback as "feedback"
            from ticket_decision d
            where d.ticket_id in (:ticketIds) and d.decision = 'NEEDS_UPDATE'
              and not exists (select 1 from ticket_decision n where n.ticket_id = d.ticket_id
                              and (n.decided_at > d.decided_at
                                   or (n.decided_at = d.decided_at and n.ticket_decision_id > d.ticket_decision_id)))
            """, nativeQuery = true)
    List<NeedsUpdateReasonRow> findNewestNeedsUpdateReasons(@Param("ticketIds") Collection<UUID> ticketIds);

    interface HistoryRow {
        UUID getDecisionId();

        UUID getTicketId();

        String getSourceTicketId();

        String getTitle();

        UUID getProjectId();

        String getDecision();

        UUID getActorId();

        String getActorName();

        String getAuthorName();

        Instant getDecidedAt();

        String getFeedback();
    }
}
