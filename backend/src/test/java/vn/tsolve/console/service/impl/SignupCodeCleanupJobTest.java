package vn.tsolve.console.service.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.repository.SignupEmailCodeRepository;

class SignupCodeCleanupJobTest {

    @Test
    void deletesExpiredCodesInATransaction_AC_001_8() {
        var now = Instant.parse("2026-12-18T10:00:00Z");
        var retention = Duration.ofHours(24);
        var codes = mock(SignupEmailCodeRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        var tx = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(tx);

        new SignupCodeCleanupJob(codes, new TransactionTemplate(manager), Clock.fixed(now, ZoneOffset.UTC), retention)
                .cleanup();

        var order = inOrder(codes, manager);
        order.verify(codes).cleanup(now.minus(retention), now);
        order.verify(manager).commit(tx);
    }
}
