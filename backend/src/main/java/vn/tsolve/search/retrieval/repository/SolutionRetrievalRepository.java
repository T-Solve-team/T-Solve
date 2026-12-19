package vn.tsolve.search.retrieval.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import vn.tsolve.search.scope.entity.SearchTicket;

public interface SolutionRetrievalRepository extends Repository<SearchTicket, UUID> {
    // Returns ticket.public_id for the server side only (AC-010.2).
    @Query(value = """
                    SELECT t.public_id AS "ticketId", t.symptoms AS symptoms, t.root_cause AS "rootCause",
                           t.resolution_steps AS "resolutionSteps", t.workaround AS workaround,
                           t.scope AS "scopeOfApplicability", t.status AS status,
                           1 - (e.embedding <=> CAST(:vector AS vector)) AS similarity
                    FROM ticket_embedding e JOIN ticket t ON t.ticket_id = e.ticket_id
                    JOIN project p ON (p.public_id = t.project_id
                         OR lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id)
                    JOIN department d ON d.department_id = p.department_id
                    WHERE t.status IN ('PUBLISHED', 'NEEDS_UPDATE') AND d.status = 'ACTIVE'
                      AND t.solution_scope <> 'PROJECT'
                      AND 1 - (e.embedding <=> CAST(:vector AS vector)) >= :minSimilarity
                    ORDER BY e.embedding <=> CAST(:vector AS vector), t.ticket_id
                    LIMIT :limit
                    """, nativeQuery = true)
    List<TicketSolutionRow> nearest(
            @Param("vector") String vector, @Param("minSimilarity") double minSimilarity, @Param("limit") int limit);

    @Query(value = """
                    SELECT t.public_id AS "ticketId", t.symptoms AS symptoms, t.root_cause AS "rootCause",
                           t.resolution_steps AS "resolutionSteps", t.workaround AS workaround,
                           t.scope AS "scopeOfApplicability", t.solution_scope AS "solutionScope",
                           1 - (e.embedding <=> CAST(:vector AS vector)) AS similarity
                    FROM ticket_embedding e JOIN ticket t ON t.ticket_id = e.ticket_id
                    JOIN project p ON (p.public_id = t.project_id
                         OR lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id)
                    JOIN department d ON d.department_id = p.department_id
                    JOIN project requested_project ON requested_project.public_id = :projectId
                    WHERE t.status = 'PUBLISHED' AND d.status = 'ACTIVE'
                      AND (
                           (t.solution_scope = 'DEPARTMENT' AND d.department_id = requested_project.department_id)
                        OR t.solution_scope = 'COMPANY'
                        OR (t.solution_scope = 'PROJECT' AND p.public_id = requested_project.public_id)
                      )
                      AND 1 - (e.embedding <=> CAST(:vector AS vector)) >= :minSimilarity
                    ORDER BY e.embedding <=> CAST(:vector AS vector), t.ticket_id
                    LIMIT :limit
                    """, nativeQuery = true)
    List<TicketSolutionRow> nearestInProjectDepartment(
            @Param("projectId") UUID projectId,
            @Param("vector") String vector,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit);

    // AC-016.1: only sources whose Ticket ID is a Jira key; no Department or Solution scope filter.
    @Query(value = """
                    SELECT t.source_ticket_id AS "issueKey",
                           1 - (e.embedding <=> CAST(:vector AS vector)) AS similarity
                    FROM ticket_embedding e JOIN ticket t ON t.ticket_id = e.ticket_id
                    JOIN project p ON (p.public_id = t.project_id
                         OR lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id)
                    WHERE p.public_id = :projectId
                      AND t.source IN ('JIRA_IMPORT', 'SOLUTION_FORM', 'UPDATE')
                      AND t.status IN ('PUBLISHED', 'NEEDS_UPDATE')
                      AND 1 - (e.embedding <=> CAST(:vector AS vector)) >= :minSimilarity
                    ORDER BY e.embedding <=> CAST(:vector AS vector), t.ticket_id
                    LIMIT :limit
                    """, nativeQuery = true)
    List<JiraTicketRow> nearestJiraTicketsOfProject(
            @Param("projectId") UUID projectId,
            @Param("vector") String vector,
            @Param("minSimilarity") double minSimilarity,
            @Param("limit") int limit);

    interface JiraTicketRow {
        String getIssueKey();

        double getSimilarity();
    }

    // Keep searchable visibility in sync with TicketRankingRepository.FILTERS.
    @Query(value = """
                    SELECT t.public_id AS "ticketId", t.title AS title,
                           1 - (e.embedding <=> CAST(:vector AS vector)) AS similarity
                    FROM ticket_embedding e JOIN ticket t ON t.ticket_id = e.ticket_id
                    JOIN project p ON (p.public_id = t.project_id
                         OR lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id)
                    JOIN department d ON d.department_id = p.department_id
                    WHERE t.status IN ('PUBLISHED', 'NEEDS_UPDATE') AND d.status = 'ACTIVE'
                      AND (
                           (t.solution_scope = 'DEPARTMENT' AND p.department_id IN (:departmentIds))
                        OR t.solution_scope = 'COMPANY'
                        OR (t.solution_scope = 'PROJECT' AND p.project_id IN (:memberProjectIds))
                      )
                    ORDER BY e.embedding <=> CAST(:vector AS vector), t.ticket_id
                    LIMIT 1
                    """, nativeQuery = true)
    Optional<SimilarSolutionRow> closestVisible(
            @Param("vector") String vector,
            @Param("departmentIds") Set<Long> departmentIds,
            @Param("memberProjectIds") Set<Long> memberProjectIds);

    interface SimilarSolutionRow {
        UUID getTicketId();

        String getTitle();

        double getSimilarity();
    }

    interface TicketSolutionRow extends SolutionRow {
        UUID getTicketId();

        String getStatus();

        String getSolutionScope();
    }

    interface SolutionRow {
        String getSymptoms();

        String getRootCause();

        String getResolutionSteps();

        String getWorkaround();

        String getScopeOfApplicability();

        double getSimilarity();
    }
}
