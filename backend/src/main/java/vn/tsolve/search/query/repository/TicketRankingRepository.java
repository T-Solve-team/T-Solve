package vn.tsolve.search.query.repository;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.search.scope.entity.SearchTicket;

public interface TicketRankingRepository extends JpaRepository<SearchTicket, UUID> {
    // BUG-372: one row per Solution. DISTINCT ON keeps the first copy in the ranking order of the subquery; the outer
    // query sorts again, and the count counts distinct Solutions. NULL sections compare equal in DISTINCT.
    String SOLUTION = " t.symptoms, t.root_cause, t.resolution_steps, t.workaround, t.scope ";
    String COLUMNS = "SELECT DISTINCT ON (" + SOLUTION + ")" + """
                t.ticket_id AS internal_id, t.public_id AS "ticketId", t.title AS "title",
                p.public_id AS "projectId", p.jira_project_key AS "projectName",
                d.public_id AS "departmentId", d.name AS "departmentName",
                t.status AS "status", t.solution_scope AS "solutionScope",
                t.symptoms AS "symptoms", t.resolution_steps AS "resolutionSteps",
                t.resolved_date AS "resolvedDate",
                CAST(round(100.0 * f.helpful / f.total) AS integer) AS "helpfulRate",
                COALESCE(f.total, 0) AS "ratingCount"
            """;
    String TABLES = """
            FROM ticket t
            JOIN project p ON (p.public_id = t.project_id
                OR lpad(to_hex(p.project_id), 32, '0')::uuid = t.project_id)
            JOIN department d ON d.department_id = p.department_id
            """;
    String FEEDBACK = """
            LEFT JOIN (
                SELECT ticket_id, count(*) AS total,
                    count(*) FILTER (WHERE rating = 'HELPFUL') AS helpful
                FROM ticket_feedback GROUP BY ticket_id
            ) f ON f.ticket_id = t.ticket_id
            """;
    // Keep searchable visibility in sync with TicketListSpecs.visible and SolutionRetrievalRepository.closestVisible.
    String FILTERS = """
            WHERE t.status IN ('PUBLISHED', 'NEEDS_UPDATE') AND d.status = 'ACTIVE'
                AND (
                    (t.solution_scope = 'DEPARTMENT' AND p.department_id IN (:departmentIds))
                    OR t.solution_scope = 'COMPANY'
                    OR (t.solution_scope = 'PROJECT' AND p.project_id IN (:memberProjectIds))
                )
                AND (CAST(:departmentId AS text) IS NULL OR d.public_id = CAST(:departmentId AS uuid))
                AND (CAST(:projectId AS text) IS NULL OR p.public_id = CAST(:projectId AS uuid))
                AND (CAST(:source AS text) IS NULL OR t.source = CAST(:source AS text))
                AND (CAST(:status AS text) IS NULL OR t.status = CAST(:status AS text))
                AND (CAST(:solutionScope AS text) IS NULL OR t.solution_scope = CAST(:solutionScope AS text))
                AND (NOT :mine OR t.writer_id = CAST(:writerId AS uuid))
                AND (CAST(:resolvedFrom AS text) IS NULL OR t.resolved_date >= CAST(:resolvedFrom AS date))
                AND (CAST(:resolvedTo AS text) IS NULL OR t.resolved_date <= CAST(:resolvedTo AS date))
            """;
    String SIMILARITY = " AND 1 - (e.embedding <=> CAST(:query AS vector)) >= :minSimilarity ";
    String KEYWORD = """
             AND (t.title ILIKE :keyword ESCAPE '\\'
                OR t.description ILIKE :keyword ESCAPE '\\'
                OR t.symptoms ILIKE :keyword ESCAPE '\\'
                OR t.resolution_steps ILIKE :keyword ESCAPE '\\')
            """;

    // ponytail: exact cosine ranking has no HNSW index yet; measure on real data before adding one.
    @Transactional(readOnly = true)
    @Query(
            value = "SELECT * FROM (" + COLUMNS + ", e.embedding <=> CAST(:query AS vector) AS distance " + TABLES
                    + " JOIN ticket_embedding e ON e.ticket_id = t.ticket_id " + FEEDBACK + FILTERS + SIMILARITY
                    + " ORDER BY " + SOLUTION + ", e.embedding <=> CAST(:query AS vector), t.ticket_id"
                    + ") r ORDER BY r.distance, r.internal_id ",
            countQuery = "SELECT count(*) FROM (SELECT DISTINCT " + SOLUTION + TABLES
                    + " JOIN ticket_embedding e ON e.ticket_id = t.ticket_id " + FILTERS + SIMILARITY + ") r",
            nativeQuery = true)
    Page<RankedRow> semantic(
            @Param("departmentIds") Set<Long> departmentIds,
            @Param("memberProjectIds") Set<Long> memberProjectIds,
            @Param("departmentId") String departmentId,
            @Param("projectId") String projectId,
            @Param("source") String source,
            @Param("status") String status,
            @Param("solutionScope") String solutionScope,
            @Param("mine") boolean mine,
            @Param("writerId") String writerId,
            @Param("resolvedFrom") String resolvedFrom,
            @Param("resolvedTo") String resolvedTo,
            @Param("query") String query,
            @Param("minSimilarity") double minSimilarity,
            Pageable page);

    @Transactional(readOnly = true)
    @Query(
            value = "SELECT * FROM (" + COLUMNS + TABLES + FEEDBACK + FILTERS + KEYWORD
                    + " ORDER BY " + SOLUTION + ", t.resolved_date DESC NULLS LAST, t.ticket_id DESC"
                    + ") r ORDER BY r.\"resolvedDate\" DESC NULLS LAST, r.internal_id DESC ",
            countQuery = "SELECT count(*) FROM (SELECT DISTINCT " + SOLUTION + TABLES + FILTERS + KEYWORD + ") r",
            nativeQuery = true)
    Page<RankedRow> keyword(
            @Param("departmentIds") Set<Long> departmentIds,
            @Param("memberProjectIds") Set<Long> memberProjectIds,
            @Param("departmentId") String departmentId,
            @Param("projectId") String projectId,
            @Param("source") String source,
            @Param("status") String status,
            @Param("solutionScope") String solutionScope,
            @Param("mine") boolean mine,
            @Param("writerId") String writerId,
            @Param("resolvedFrom") String resolvedFrom,
            @Param("resolvedTo") String resolvedTo,
            @Param("keyword") String keyword,
            Pageable page);

    interface RankedRow {
        UUID getTicketId();

        String getTitle();

        UUID getProjectId();

        String getProjectName();

        UUID getDepartmentId();

        String getDepartmentName();

        String getStatus();

        String getSolutionScope();

        String getSymptoms();

        String getResolutionSteps();

        Integer getHelpfulRate();

        long getRatingCount();

        LocalDate getResolvedDate();
    }
}
