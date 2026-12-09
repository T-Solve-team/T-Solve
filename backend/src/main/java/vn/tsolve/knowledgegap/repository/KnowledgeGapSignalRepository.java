package vn.tsolve.knowledgegap.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;

public interface KnowledgeGapSignalRepository extends JpaRepository<KnowledgeGapSignal, UUID> {}
