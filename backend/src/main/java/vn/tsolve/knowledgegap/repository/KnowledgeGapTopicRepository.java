package vn.tsolve.knowledgegap.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;

public interface KnowledgeGapTopicRepository extends JpaRepository<KnowledgeGapTopic, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from KnowledgeGapTopic t where t.id = :id")
    Optional<KnowledgeGapTopic> findByIdForUpdate(@Param("id") UUID id);

    long countByStatus(GapStatus status);

    long countByStatusAndDepartmentIdIn(GapStatus status, Collection<UUID> departmentIds);

    List<KnowledgeGapTopic> findByDepartmentIdAndAssigneeIdAndStatus(
            UUID departmentId, UUID assigneeId, GapStatus status);
}
