package vn.tsolve.project.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.tsolve.project.service.JiraSyncRequests;

/**
 * Stand-in for {@link JiraSyncRequests} until identity exposes {@code JiraSync.requestRun()} (AC-014.4, design W2).
 * Registered via {@link vn.tsolve.project.config.ProjectPortsConfig} with {@code @ConditionalOnMissingBean}.
 */
public class LoggingJiraSyncRequests implements JiraSyncRequests {
    private static final Logger log = LoggerFactory.getLogger(LoggingJiraSyncRequests.class);

    @Override
    public void requestRun() {
        log.info("Synchronisation run requested; identity has no run trigger yet");
    }
}
