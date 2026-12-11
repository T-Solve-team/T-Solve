package vn.tsolve.knowledgegap.service.impl;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.KnowledgeGapTopics;

@Service
@Transactional(readOnly = true)
public class KnowledgeGapTopicsImpl implements KnowledgeGapTopics {

    private final KnowledgeGapTopicRepository topics;
    private final TenantContext tenantContext;

    public KnowledgeGapTopicsImpl(KnowledgeGapTopicRepository topics, TenantContext tenantContext) {
        this.topics = topics;
        this.tenantContext = tenantContext;
    }

    @Override
    public long openCount(Set<UUID> departmentIds) {
        if (departmentIds == null) {
            throw new IllegalArgumentException("departmentIds must not be null");
        }
        for (UUID id : departmentIds) {
            if (id == null) {
                throw new IllegalArgumentException("departmentIds must not contain null");
            }
        }
        tenantContext.requireWorkspaceId();
        if (departmentIds.isEmpty()) {
            return topics.countByStatus(GapStatus.OPEN);
        }
        return topics.countByStatusAndDepartmentIdIn(GapStatus.OPEN, departmentIds);
    }
}
