package vn.tsolve.knowledgegap.service;

import java.util.List;
import java.util.UUID;

public interface KnowledgeGapAssignees {
    /** Active Accounts holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER matching q, at most limit. */
    List<AssigneeOption> search(String q, int limit);

    boolean isEligible(UUID accountId);
}
