package vn.tsolve.console.service.impl;

import java.time.Clock;
import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.repository.SignupEmailCodeRepository;

public record SignupCodeCleanupJob(
        SignupEmailCodeRepository codes, TransactionTemplate transactions, Clock clock, Duration retention) {
    @Scheduled(
            fixedDelayString = "${tsolve.console.signup-cleanup-interval:PT1H}",
            initialDelayString = "${tsolve.console.signup-cleanup-interval:PT1H}")
    public void cleanup() {
        var now = clock.instant();
        transactions.executeWithoutResult(status -> codes.cleanup(now.minus(retention), now));
    }
}
