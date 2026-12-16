package vn.tsolve.triage.service.impl;

import java.time.Clock;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.triage.event.TriageKnowledgeGapEvent;
import vn.tsolve.triage.repository.IssueEmbeddingRepository;

@Component
public class IssueEmbeddingWriter {
    private final IssueEmbeddingRepository issues;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public IssueEmbeddingWriter(IssueEmbeddingRepository issues, ApplicationEventPublisher events, Clock clock) {
        this.issues = issues;
        this.events = events;
        this.clock = clock;
    }

    // A failed publication must roll back the insert so a retry can still report the gap.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void store(String issueKey, UUID projectId, float[] vector, String gapSummary) {
        boolean inserted = issues.upsert(issueKey, projectId, vector);
        if (inserted && gapSummary != null) {
            events.publishEvent(new TriageKnowledgeGapEvent(
                    issueKey, projectId, issues.departmentIds(projectId), gapSummary, vector, clock.instant()));
        }
    }
}
