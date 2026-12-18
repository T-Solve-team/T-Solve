package vn.tsolve.knowledgegap.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.knowledgegap.service.GapHandoverService;

/**
 * Listens synchronously to identity's post-commit {@link ProjectHandedOver} event and delegates to
 * {@link GapHandoverService#handOver} in one transaction, logging only the Project id on failure (STORY-008).
 */
@Component
public class GapHandoverListener {

    private static final Logger log = LoggerFactory.getLogger(GapHandoverListener.class);

    private final GapHandoverService handoverService;

    public GapHandoverListener(GapHandoverService handoverService) {
        this.handoverService = handoverService;
    }

    @EventListener
    public void on(ProjectHandedOver event) {
        if (event == null) {
            return;
        }
        try {
            handoverService.handOver(event);
        } catch (RuntimeException failure) {
            // Never pass the exception object to SLF4J: its message may quote topic titles or SQL parameters.
            log.error("Knowledge gap hand-over failed for project {}", event.projectId());
        }
    }
}
