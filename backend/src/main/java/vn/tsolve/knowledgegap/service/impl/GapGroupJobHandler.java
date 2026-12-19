package vn.tsolve.knowledgegap.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.knowledgegap.exception.KnowledgeGapGroupingException;
import vn.tsolve.knowledgegap.service.GapGroupingService;
import vn.tsolve.worker.service.TenantJobHandler;

/**
 * Worker handler for {@code knowledge-gap.group} jobs (STORY-002). Catches any exception after the grouping
 * transaction rolls back and rethrows a sanitised {@link KnowledgeGapGroupingException} with no cause so signal text
 * never reaches JobRunr storage (Non-Functional 2, 3; Edge 39).
 */
@Component
public class GapGroupJobHandler implements TenantJobHandler {

    private static final Logger log = LoggerFactory.getLogger(GapGroupJobHandler.class);

    private final GapGroupingService groupingService;

    public GapGroupJobHandler(GapGroupingService groupingService) {
        this.groupingService = groupingService;
    }

    @Override
    public String handlerType() {
        return GapJobQueue.GROUP_JOB_TYPE;
    }

    @Override
    public void execute(UUID recordId) {
        try {
            groupingService.group(recordId);
        } catch (RuntimeException failure) {
            // The exception is final and always built with a null cause, so an existing one is already sanitised.
            KnowledgeGapGroupingException sanitized = failure instanceof KnowledgeGapGroupingException existing
                    ? existing
                    : new KnowledgeGapGroupingException(recordId, failure);
            log.warn(sanitized.getMessage());
            throw sanitized;
        }
    }
}
