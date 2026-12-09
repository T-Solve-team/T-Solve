package vn.tsolve.knowledgegap.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;

public interface KnowledgeGapSignalRepository extends JpaRepository<KnowledgeGapSignal, UUID> {

    List<KnowledgeGapSignal> findByTopicIdOrderByOccurredAtDescIdDesc(UUID topicId, Pageable pageable);
}
