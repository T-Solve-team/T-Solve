package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.SignupReviewService;

@Component
@Profile("!ops & !worker")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ProvisioningTimeoutJob {
    private static final Logger LOG = LoggerFactory.getLogger(ProvisioningTimeoutJob.class);

    private final WorkspaceSignupRepository signups;
    private final SignupReviewService reviews;
    private final Clock clock;
    private final Duration timeout;

    public ProvisioningTimeoutJob(
            WorkspaceSignupRepository signups,
            SignupReviewService reviews,
            ObjectProvider<Clock> clocks,
            ConsoleProperties settings) {
        this.signups = signups;
        this.reviews = reviews;
        this.clock = clocks.getIfAvailable(Clock::systemUTC);
        this.timeout = Duration.ofMinutes(settings.signupProvisioningTimeoutMinutes());
    }

    @Scheduled(
            fixedDelayString = "${tsolve.console.signup-provisioning-check-interval:PT1M}",
            initialDelayString = "${tsolve.console.signup-provisioning-check-interval:PT1M}")
    public void reconcile() {
        for (var claim : signups.timedOut(clock.instant().minus(timeout))) {
            try {
                reviews.reconcile(claim);
            } catch (RuntimeException failure) {
                LOG.warn(
                        "Could not reconcile Sign-up {} ({})",
                        claim.signupId(),
                        failure.getClass().getSimpleName());
            }
        }
    }
}
