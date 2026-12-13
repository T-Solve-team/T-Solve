package vn.tsolve.tracker.service.impl;

import java.time.ZoneId;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.CountdownDispatchRequest;
import vn.tsolve.worker.config.JobRunrRuntime;

/**
 * Registers the recurring Issue Assist countdown dispatcher on the worker (STORY-018): runs every 15 minutes in
 * Vietnam time, longer than the 10-minute tick budget and 12-minute row claim so ticks never overlap on a row.
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class CountdownRegistration {

    public static final String ID = "tracker-countdown";
    public static final String CRON = "*/15 * * * *";
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final JobRunrRuntime runtime;

    public CountdownRegistration(JobRunrRuntime runtime) {
        this.runtime = runtime;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        runtime.scheduler().scheduleRecurrently(ID, CRON, ZONE, new CountdownDispatchRequest());
    }
}
