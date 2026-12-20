package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.ticket.repository.ImportPreviewRepository;
import vn.tsolve.ticket.service.AiFillService;

/**
 * Deletes Import Previews nobody confirmed within 24 hours (spec STORY-006, design D9), and ends AI fill runs whose job
 * was lost (AC-018.10): a Draft is never deleted, so its run would stay RUNNING for ever. The run time
 * (`IMPORT_PREVIEW_CLEANUP_CRON`, default 01:00 Vietnam time) comes from the environment, so a deployment moves it
 * without a code change.
 */
// Off in the rag-eval profile, which must write nothing (chatbot AC-015.7).
@Component
@ConditionalOnProperty(
        prefix = "tsolve.ticket.preview-cleanup",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class PreviewCleanupJob implements SchedulingConfigurer {

    static final Duration MAX_AGE = Duration.ofHours(24);
    static final String CRON = "0 1 * * *";
    static final String CRON_VARIABLE = "IMPORT_PREVIEW_CLEANUP_CRON";
    static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final Logger log = LoggerFactory.getLogger(PreviewCleanupJob.class);

    private final ImportPreviewRepository previews;
    private final AiFillService aiFills;
    private final Clock clock;

    private final CronTrigger trigger;
    private final ObjectProvider<WorkspaceCatalog> catalog;
    private final TenantContext tenants;

    public PreviewCleanupJob(
            ImportPreviewRepository previews,
            AiFillService aiFills,
            Clock clock,
            @Value("${" + CRON_VARIABLE + ":}") String cron,
            ObjectProvider<WorkspaceCatalog> catalog,
            TenantContext tenants) {
        this.previews = previews;
        this.aiFills = aiFills;
        this.clock = clock;
        this.trigger = new CronTrigger(springCron(cron), ZONE);
        this.catalog = catalog;
        this.tenants = tenants;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addTriggerTask(this::deleteExpiredPreviews, trigger);
    }

    CronTrigger trigger() {
        return trigger;
    }

    /** One run per Active Workspace; without a catalog, one unbound run. */
    public int deleteExpiredPreviews() {
        WorkspaceCatalog workspaces = catalog.getIfAvailable();
        if (workspaces == null) {
            return deleteExpired();
        }
        int deleted = 0;
        for (WorkspaceSummary workspace : workspaces.findActive()) {
            try {
                deleted += tenants.runIn(workspace.id(), this::deleteExpired);
            } catch (RuntimeException failure) {
                log.warn(
                        "import preview cleanup failed in one Workspace cause={}",
                        failure.getClass().getSimpleName());
            }
        }
        return deleted;
    }

    /** Each preview is deleted in its own transaction, so one failure stops nothing. */
    private int deleteExpired() {
        Instant cutoff = Instant.now(clock).minus(MAX_AGE);
        int deleted = 0;
        for (Long id : previews.findIdsCreatedBefore(cutoff)) {
            try {
                previews.deleteById(id);
                deleted++;
            } catch (RuntimeException e) {
                log.warn("Could not delete expired import preview {}", id, e);
            }
        }
        aiFills.stopStuckRuns();
        return deleted;
    }

    // The .env uses the 5-field cron of the other jobs (minute hour day month weekday); Spring wants seconds first.
    // A blank value means the default; a wrong one stops the start.
    static String springCron(String configured) {
        String value = configured == null || configured.isBlank() ? CRON : configured.strip();
        String spring = value.split("\s+").length == 5 ? "0 " + value : value;
        try {
            CronExpression.parse(spring);
        } catch (RuntimeException invalid) {
            throw new IllegalStateException(CRON_VARIABLE + " is not a valid cron expression: " + value, invalid);
        }
        return spring;
    }
}
