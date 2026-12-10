package vn.tsolve.knowledgegap.repository;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

public interface KnowledgeGapTopicRepository extends JpaRepository<KnowledgeGapTopic, UUID> {

    String SCOPE_PREDICATE = """
            (
                :knowledgeManager = true
                or t.assigneeId = :accountId
                or (:hasManagedDepartments = true and t.departmentId in :managedDepartmentIds)
            )
            """;

    String SCOPE_AND_FILTERS = "where " + SCOPE_PREDICATE + """
              and (:filterStatus = false or t.status = :status)
              and (:assignedToMe = false or t.assigneeId = :accountId)
              and (:noDepartment = false or t.departmentId is null)
              and (:filterDepartment = false or t.departmentId = :departmentId)
            """;

    interface TopicRow {
        KnowledgeGapTopic getTopic();

        long getRecentCount();

        static TopicRow of(KnowledgeGapTopic topic, long recentCount) {
            return new TopicRow() {
                @Override
                public KnowledgeGapTopic getTopic() {
                    return topic;
                }

                @Override
                public long getRecentCount() {
                    return recentCount;
                }
            };
        }
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from KnowledgeGapTopic t where t.id = :id")
    Optional<KnowledgeGapTopic> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select t as topic, count(s.id) as recentCount
            from KnowledgeGapTopic t
            left join KnowledgeGapSignal s
                on s.topicId = t.id and s.occurredAt >= :since
            where t.id = :id
              and """ + SCOPE_PREDICATE + """
            group by t
            """)
    Optional<TopicRow> findVisibleById(
            @Param("id") UUID id,
            @Param("knowledgeManager") boolean knowledgeManager,
            @Param("accountId") UUID accountId,
            @Param("hasManagedDepartments") boolean hasManagedDepartments,
            @Param("managedDepartmentIds") Set<UUID> managedDepartmentIds,
            @Param("since") Instant since);

    @Query(
            value = """
                    select t as topic, count(s.id) as recentCount
                    from KnowledgeGapTopic t
                    left join KnowledgeGapSignal s
                        on s.topicId = t.id and s.occurredAt >= :since
                    """ + SCOPE_AND_FILTERS + """
                    group by t
                    order by count(s.id) desc, t.lastSignalAt desc, t.id asc
                    """,
            countQuery = "select count(t) from KnowledgeGapTopic t " + SCOPE_AND_FILTERS)
    Page<TopicRow> findVisiblePage(
            @Param("knowledgeManager") boolean knowledgeManager,
            @Param("accountId") UUID accountId,
            @Param("hasManagedDepartments") boolean hasManagedDepartments,
            @Param("managedDepartmentIds") Set<UUID> managedDepartmentIds,
            @Param("filterStatus") boolean filterStatus,
            @Param("status") GapStatus status,
            @Param("assignedToMe") boolean assignedToMe,
            @Param("noDepartment") boolean noDepartment,
            @Param("filterDepartment") boolean filterDepartment,
            @Param("departmentId") UUID departmentId,
            @Param("since") Instant since,
            Pageable pageable);

    @Query("select count(t) from KnowledgeGapTopic t " + SCOPE_AND_FILTERS)
    long countVisible(
            @Param("knowledgeManager") boolean knowledgeManager,
            @Param("accountId") UUID accountId,
            @Param("hasManagedDepartments") boolean hasManagedDepartments,
            @Param("managedDepartmentIds") Set<UUID> managedDepartmentIds,
            @Param("filterStatus") boolean filterStatus,
            @Param("status") GapStatus status,
            @Param("assignedToMe") boolean assignedToMe,
            @Param("noDepartment") boolean noDepartment,
            @Param("filterDepartment") boolean filterDepartment,
            @Param("departmentId") UUID departmentId);

    @Query("select distinct t.departmentId from KnowledgeGapTopic t"
            + " where t.assigneeId = :assigneeId and t.departmentId is not null")
    List<UUID> findDistinctDepartmentIdsByAssigneeId(@Param("assigneeId") UUID assigneeId);

    long countByStatus(GapStatus status);

    long countByStatusAndDepartmentIdIn(GapStatus status, Set<UUID> departmentIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select t from KnowledgeGapTopic t
            where t.departmentId = :departmentId
              and t.assigneeId = :assigneeId
              and t.status = :status
            order by t.id asc
            """)
    List<KnowledgeGapTopic> findByDepartmentIdAndAssigneeIdAndStatusForUpdate(
            @Param("departmentId") UUID departmentId,
            @Param("assigneeId") UUID assigneeId,
            @Param("status") GapStatus status);
}
