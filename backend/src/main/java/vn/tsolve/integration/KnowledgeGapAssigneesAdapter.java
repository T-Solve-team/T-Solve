package vn.tsolve.integration;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.AssignableAccounts;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;

/**
 * Bridges knowledge-gap's {@link KnowledgeGapAssignees} port (AC-004.4, AC-004.6; OD8-A) to identity's
 * {@link AssignableAccounts} read (identity AC-015.8), keeping the identity module independent of knowledge-gap. Caps
 * {@code limit} to {@value #MAX_LIMIT} (AC-004.4) because {@code GapPorts} forwards the caller's limit unchanged.
 */
@Component
public class KnowledgeGapAssigneesAdapter implements KnowledgeGapAssignees {

    static final int MAX_LIMIT = 20;

    private final AssignableAccounts assignableAccounts;

    public KnowledgeGapAssigneesAdapter(AssignableAccounts assignableAccounts) {
        this.assignableAccounts = assignableAccounts;
    }

    @Override
    public List<AssigneeOption> search(String q, int limit) {
        int cappedLimit = Math.min(limit, MAX_LIMIT);
        return assignableAccounts.search(q, cappedLimit).stream()
                .map(account -> new AssigneeOption(account.id(), account.fullName(), account.email()))
                .toList();
    }

    @Override
    public boolean isEligible(UUID accountId) {
        return assignableAccounts.isAssignable(accountId);
    }
}
