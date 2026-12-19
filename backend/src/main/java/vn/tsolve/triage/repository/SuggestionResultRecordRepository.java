package vn.tsolve.triage.repository;

import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.triage.entity.SuggestionResultRecord;

public interface SuggestionResultRecordRepository
        extends JpaRepository<SuggestionResultRecord, UUID>, JpaSpecificationExecutor<SuggestionResultRecord> {

    Optional<SuggestionResultRecord> findByJiraIssueKeyAndProjectIdIn(String jiraIssueKey, Collection<UUID> projectIds);

    Optional<SuggestionResultRecord> findByJiraIssueKey(String jiraIssueKey);

    List<AnsweredSuggestion> findByProjectIdAndReporterAnswerIsNotNullAndConfidenceIsNotNull(UUID projectId);

    interface AnsweredSuggestion {
        BigDecimal getConfidence();

        String getReporterAnswer();
    }

    interface ProjectKey {
        UUID getId();

        String getKey();
    }

    @Query(value = """
            select public_id as id, jira_project_key as key
            from project
            where public_id in (:projectIds)
            """, nativeQuery = true)
    List<ProjectKey> projectKeys(@Param("projectIds") Collection<UUID> projectIds);

    interface WrongMarkRow {
        UUID getAccountId();

        String getResolverName();

        String getReason();

        String getText();

        Instant getMarkedAt();
    }

    // A Resolver's mark is stored once for each Ticket source. Show it once on the issue.
    @Query(value = """
                select distinct m.marked_by as accountId, u.full_name as resolverName,
                   m.reason as reason, m.reason_text as text, m.marked_at as markedAt
            from suggestion_wrong_mark m
            join app_user u on u.id = m.marked_by
            where m.jira_issue_key = :issueKey
            order by markedAt, accountId
            """, nativeQuery = true)
    List<WrongMarkRow> wrongMarks(@Param("issueKey") String issueKey);

    @Query(value = """
            select exists (
                select 1 from ticket where public_id in (:ticketIds) and solution_scope = 'PROJECT')
            """, nativeQuery = true)
    boolean hasProjectScopeTicket(@Param("ticketIds") Collection<UUID> ticketIds);

    static Specification<SuggestionResultRecord> visibleIssues(Set<UUID> projects, Set<String> reportedKeys) {
        return (root, query, cb) -> cb.or(
                projects.isEmpty() ? cb.disjunction() : root.get("projectId").in(projects),
                reportedKeys.isEmpty()
                        ? cb.disjunction()
                        : root.get("jiraIssueKey").in(reportedKeys));
    }

    static Specification<SuggestionResultRecord> issueAssistFilters(
            UUID projectId, IssueOutcome outcome, String classification, Instant start, Instant end) {
        Specification<SuggestionResultRecord> fields = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (projectId != null) {
                where.add(cb.equal(root.get("projectId"), projectId));
            }
            if (outcome != null) {
                where.add(cb.equal(root.get("outcome"), outcome));
            }
            if (classification != null) {
                where.add(cb.equal(root.get("classification"), classification));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        return fields.and(createdBetween(start, end));
    }

    /** The rows of {@code filter}; the caller passes a non-empty Project set (an empty one means no rows at all). */
    default Page<SuggestionResultRecord> search(HistoryFilter filter, Pageable pageable) {
        return findAll(matching(filter), pageable);
    }

    static Specification<SuggestionResultRecord> matching(HistoryFilter filter) {
        Specification<SuggestionResultRecord> fields = (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(root.get("projectId").in(filter.projectIds()));
            if ("NONE".equals(filter.answer())) {
                where.add(cb.isNull(root.get("reporterAnswer")));
            } else if (filter.answer() != null) {
                where.add(cb.equal(root.get("reporterAnswer"), filter.answer()));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
        return fields.and(createdBetween(filter.start(), filter.end()));
    }

    private static Specification<SuggestionResultRecord> createdBetween(Instant start, Instant end) {
        return (root, query, cb) -> start == null
                ? cb.conjunction()
                : cb.and(
                        cb.greaterThanOrEqualTo(root.get("createdAt"), start), cb.lessThan(root.get("createdAt"), end));
    }
}
