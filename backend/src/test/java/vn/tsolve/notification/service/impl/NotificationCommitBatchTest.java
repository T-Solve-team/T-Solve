package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class NotificationCommitBatchTest {

    private static void registerWrite(Runnable write) {
        NotificationCommitBatch.registerWrite(
                UUID.randomUUID(), mock(NotificationCommitBatch.Write.class), (workspace, writes) -> write.run());
    }

    @AfterEach
    void clearTransactionState() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void skipsRegisteredWriteWhenTransactionRollsBack() {
        var write = mock(Runnable.class);
        TransactionSynchronizationManager.initSynchronization();
        registerWrite(write);
        var callback = TransactionSynchronizationManager.getSynchronizations().getFirst();

        callback.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        verifyNoInteractions(write);
        assertThat(NotificationCommitBatch.running()).isNull();
    }

    @Test
    void restoresOuterBatchWhenNestedAfterCompletionFinishes() {
        var outerBatch = new AtomicReference<NotificationCommitBatch>();
        var innerBatch = new AtomicReference<NotificationCommitBatch>();
        var restoredBatch = new AtomicReference<NotificationCommitBatch>();
        TransactionSynchronizationManager.initSynchronization();
        registerWrite(() -> {
            outerBatch.set(NotificationCommitBatch.running());
            TransactionSynchronizationManager.clear();
            TransactionSynchronizationManager.initSynchronization();
            registerWrite(() -> innerBatch.set(NotificationCommitBatch.running()));
            var inner = TransactionSynchronizationManager.getSynchronizations().getFirst();
            inner.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            restoredBatch.set(NotificationCommitBatch.running());
        });
        var outer = TransactionSynchronizationManager.getSynchronizations().getFirst();

        outer.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);

        assertThat(outerBatch.get()).isNotNull();
        assertThat(innerBatch.get()).isNotNull().isNotSameAs(outerBatch.get());
        assertThat(restoredBatch.get()).isSameAs(outerBatch.get());
        assertThat(NotificationCommitBatch.running()).isNull();
    }
}
