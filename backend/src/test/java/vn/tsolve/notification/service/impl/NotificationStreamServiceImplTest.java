package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.session.SessionEnded;
import vn.tsolve.notification.repository.NotificationRepository;

@ExtendWith(OutputCaptureExtension.class)
class NotificationStreamServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final Duration NEVER = Duration.ofHours(1);

    private final DataSource dataSource = mock(DataSource.class);
    private final TenantContext tenant = new ThreadLocalTenantContext(id -> true);
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final SessionStatusService sessions = mock(SessionStatusService.class);
    private final List<NotificationStreamServiceImpl> services = new ArrayList<>();
    private final List<CountDownLatch> releaseOnCleanup = new ArrayList<>();

    @AfterEach
    void tearDown() {
        releaseOnCleanup.forEach(CountDownLatch::countDown);
        services.forEach(NotificationStreamServiceImpl::shutdown);
    }

    private NotificationStreamServiceImpl service(
            Duration heartbeat, Duration reconcile, AtomicReference<CapturingEmitter> created) {
        var instance = new NotificationStreamServiceImpl(
                dataSource, tenant, repository, sessions, heartbeat, reconcile, timeout -> {
                    var emitter = new CapturingEmitter();
                    created.set(emitter);
                    return emitter;
                });
        services.add(instance);
        return instance;
    }

    private FakeConnection wireHealthyConnection() throws SQLException {
        var fake = FakeConnection.create();
        when(dataSource.getConnection()).thenReturn(fake.connection);
        return fake;
    }

    private static PGNotification pgNotification(String parameter) {
        var notification = mock(PGNotification.class);
        when(notification.getParameter()).thenReturn(parameter);
        return notification;
    }

    @Test
    @Timeout(5)
    void AC_002_7_AC_002_8_pushesCountsDispatchesSignalsAndSharesOneListener() throws Exception {
        var fake = wireHealthyConnection();
        var accountA = UUID.randomUUID();
        var accountB = UUID.randomUUID();
        var unchangedChecked = new CountDownLatch(1);
        var aCalls = new AtomicInteger();
        when(sessions.isLive(any(), any(), any())).thenReturn(true);
        when(repository.count(accountA, true)).thenAnswer(call -> switch (aCalls.incrementAndGet()) {
            case 1 -> 2L;
            case 2 -> {
                unchangedChecked.countDown();
                yield 2L;
            }
            default -> 3L;
        });
        when(repository.count(accountB, true)).thenReturn(0L);
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, NEVER, created);

        service.subscribe(WORKSPACE, accountA, "s1");
        var emitterA = created.get();
        service.subscribe(WORKSPACE, accountB, "s2");
        var emitterB = created.get();

        assertThat(emitterA.events.take()).contains("{\"count\":2}");
        assertThat(emitterB.events.take()).contains("{\"count\":0}");
        verify(dataSource, times(1)).getConnection();
        verify(fake.statement, times(1)).execute("LISTEN notification_changed");

        fake.notifications.add(new PGNotification[] {pgNotification(null), pgNotification("not-a-uuid, " + accountA)});
        assertThat(unchangedChecked.await(5, TimeUnit.SECONDS)).isTrue();
        fake.notifications.add(new PGNotification[] {pgNotification(accountA.toString())});
        assertThat(emitterA.events.take()).contains("{\"count\":3}");
        assertThat(emitterB.events).isEmpty();

        service.onSessionEnded(new SessionEnded(accountA, WORKSPACE, "s1", SessionEnded.Reason.LOGOUT));
        assertThat(emitterA.completed.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(emitterB.completed.getCount()).isEqualTo(1);
        assertThat(fake.closed.getCount()).isEqualTo(1);

        // Ending an already-ended subscription is a no-op.
        emitterA.completionCallback.get().run();

        service.onSessionEnded(new SessionEnded(accountB, WORKSPACE, "s2", SessionEnded.Reason.EXPIRED));
        assertThat(emitterB.completed.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(fake.closed.await(5, TimeUnit.SECONDS)).isTrue();
        verify(fake.statement).execute("UNLISTEN *");
    }

    enum EmitterCallback {
        COMPLETION {
            @Override
            void fire(CapturingEmitter emitter) {
                emitter.completionCallback.get().run();
            }
        },
        TIMEOUT {
            @Override
            void fire(CapturingEmitter emitter) {
                emitter.timeoutCallback.get().run();
            }
        },
        ERROR {
            @Override
            void fire(CapturingEmitter emitter) {
                emitter.errorCallback.get().accept(new IOException("client gone"));
            }
        };

        abstract void fire(CapturingEmitter emitter);
    }

    @ParameterizedTest
    @EnumSource(EmitterCallback.class)
    @Timeout(5)
    void AC_002_8_emitterCallbacksEndSubscriptionWithoutCompleting(EmitterCallback callback) throws Exception {
        var fake = wireHealthyConnection();
        var account = UUID.randomUUID();
        when(sessions.isLive(any(), any(), any())).thenReturn(true);
        when(repository.count(account, true)).thenReturn(1L);
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, NEVER, created);

        service.subscribe(WORKSPACE, account, "s1");
        var emitter = created.get();
        assertThat(emitter.events.take()).contains("{\"count\":1}");

        callback.fire(emitter);

        assertThat(emitter.completed.getCount()).isEqualTo(1);
        assertThat(fake.closed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @Timeout(5)
    void AC_002_8_immediateCompletionDuringSubscribeSkipsRefreshAndUnsubscribesCleanly() throws Exception {
        wireHealthyConnection();
        var emitter = new CapturingEmitter();
        emitter.fireCompletionOnRegister = true;
        var service = new NotificationStreamServiceImpl(
                dataSource, tenant, repository, sessions, NEVER, NEVER, timeout -> emitter);
        services.add(service);

        service.subscribe(WORKSPACE, UUID.randomUUID(), "s1");

        verifyNoInteractions(repository, sessions);
        assertThat(emitter.completed.getCount()).isEqualTo(1);
    }

    @Test
    @Timeout(5)
    void AC_002_7_sendsHeartbeatCommentsForLiveSession() throws Exception {
        wireHealthyConnection();
        var account = UUID.randomUUID();
        when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(true);
        when(repository.count(account, true)).thenReturn(1L);
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(Duration.ofMillis(1), NEVER, created);

        service.subscribe(WORKSPACE, account, "s1");
        var emitter = created.get();

        String event;
        do {
            event = emitter.events.take();
        } while (!event.contains(":hb"));
        assertThat(event).contains(":hb");
        assertThat(emitter.completed.getCount()).isEqualTo(1);
    }

    enum HeartbeatFailure {
        SESSION_STORE_THROWS {
            @Override
            void trigger(AtomicBoolean failSession, CapturingEmitter emitter) {
                failSession.set(true);
            }
        },
        SEND_IO_ERROR {
            @Override
            void trigger(AtomicBoolean failSession, CapturingEmitter emitter) {
                emitter.nextSendFailure = new IOException("broken pipe");
            }
        };

        abstract void trigger(AtomicBoolean failSession, CapturingEmitter emitter);
    }

    @ParameterizedTest
    @EnumSource(HeartbeatFailure.class)
    @Timeout(5)
    void AC_002_10_closesStreamWhenHeartbeatFails(HeartbeatFailure mode) throws Exception {
        wireHealthyConnection();
        var account = UUID.randomUUID();
        var failSession = new AtomicBoolean();
        when(sessions.isLive("s1", WORKSPACE, account)).thenAnswer(call -> {
            if (failSession.get()) {
                throw new IllegalStateException("redis unreachable");
            }
            return true;
        });
        when(repository.count(account, true)).thenReturn(1L);
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(Duration.ofMillis(1), NEVER, created);

        service.subscribe(WORKSPACE, account, "s1");
        var emitter = created.get();
        String event;
        do {
            event = emitter.events.take();
        } while (!event.contains("{\"count\":1}"));

        mode.trigger(failSession, emitter);

        assertThat(emitter.completed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @Timeout(5)
    void AC_002_8_reconcileRefreshesChangedOrUnsentStreams(CapturedOutput output) throws Exception {
        wireHealthyConnection();
        var accountA = UUID.randomUUID();
        var accountB = UUID.randomUUID();
        var countFailed = new CountDownLatch(1);
        var readyForReconcile = new CountDownLatch(1);
        releaseOnCleanup.add(readyForReconcile);
        var aCalls = new AtomicInteger();
        var bCount = new AtomicLong(1L);
        var reconcileCounts = new AtomicReference<>(Map.of(accountA, 4L, accountB, 1L));
        when(sessions.isLive(any(), any(), any())).thenReturn(true);
        when(repository.count(accountA, true)).thenAnswer(call -> {
            if (aCalls.incrementAndGet() == 1) {
                countFailed.countDown();
                throw new IllegalStateException("secret count failure");
            }
            return 4L;
        });
        when(repository.count(accountB, true)).thenAnswer(call -> bCount.get());
        when(repository.unreadCounts(any())).thenAnswer(call -> {
            readyForReconcile.await();
            return reconcileCounts.get();
        });
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, Duration.ofMillis(1), created);

        service.subscribe(WORKSPACE, accountA, "s1");
        var emitterA = created.get();
        service.subscribe(WORKSPACE, accountB, "s2");
        var emitterB = created.get();

        assertThat(countFailed.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(emitterB.events.take()).contains("{\"count\":1}");

        readyForReconcile.countDown();
        assertThat(emitterA.events.take()).contains("{\"count\":4}");
        assertThat(emitterB.events).isEmpty();

        bCount.set(5L);
        reconcileCounts.set(Map.of(accountA, 4L, accountB, 5L));
        assertThat(emitterB.events.take()).contains("{\"count\":5}");
        assertThat(output.getAll())
                .contains("Notification count read failed (IllegalStateException)")
                .doesNotContain("secret count failure");
    }

    @Test
    @Timeout(5)
    void AC_002_8_reconcileLogsSafeWarningWhenUnreadCountsFails(CapturedOutput output) throws Exception {
        wireHealthyConnection();
        var account = UUID.randomUUID();
        var calls = new AtomicInteger();
        var failureLogged = new CountDownLatch(1);
        when(sessions.isLive(any(), any(), any())).thenReturn(true);
        when(repository.count(account, true)).thenReturn(1L);
        when(repository.unreadCounts(any())).thenAnswer(call -> {
            if (calls.incrementAndGet() == 1) {
                throw new IllegalStateException("secret recheck details");
            }
            failureLogged.countDown();
            return Map.of(account, 1L);
        });
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, Duration.ofMillis(1), created);

        service.subscribe(WORKSPACE, account, "s1");
        assertThat(failureLogged.await(5, TimeUnit.SECONDS)).isTrue();
        service.shutdown();

        assertThat(output.getAll())
                .contains("Notification count recheck failed (IllegalStateException)")
                .doesNotContain("secret recheck details");
    }

    enum DrainFailure {
        DEAD_SESSION {
            @Override
            void configure(
                    UUID account,
                    NotificationRepository repository,
                    SessionStatusService sessions,
                    CapturingEmitter emitter) {
                when(repository.count(account, true)).thenReturn(1L);
                when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(false);
            }
        },
        SEND_IO_AND_COMPLETE_RUNTIME_ERROR {
            @Override
            void configure(
                    UUID account,
                    NotificationRepository repository,
                    SessionStatusService sessions,
                    CapturingEmitter emitter) {
                when(repository.count(account, true)).thenReturn(1L);
                when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(true);
                emitter.nextSendFailure = new IOException("socket closed");
                emitter.completeRuntimeFailure = new IllegalStateException("already gone");
            }
        },
        UNEXPECTED_ERROR {
            @Override
            void configure(
                    UUID account,
                    NotificationRepository repository,
                    SessionStatusService sessions,
                    CapturingEmitter emitter) {
                when(repository.count(account, true)).thenThrow(new AssertionError("unexpected"));
            }
        };

        abstract void configure(
                UUID account,
                NotificationRepository repository,
                SessionStatusService sessions,
                CapturingEmitter emitter);
    }

    @ParameterizedTest
    @EnumSource(DrainFailure.class)
    @Timeout(5)
    void AC_002_10_closesStreamOnDeadSessionSendErrorOrUnexpectedDrainError(DrainFailure failure) throws Exception {
        wireHealthyConnection();
        var account = UUID.randomUUID();
        var emitter = new CapturingEmitter();
        failure.configure(account, repository, sessions, emitter);
        var service = new NotificationStreamServiceImpl(
                dataSource, tenant, repository, sessions, NEVER, NEVER, timeout -> emitter);
        services.add(service);

        service.subscribe(WORKSPACE, account, "s1");

        assertThat(emitter.completed.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(emitter.events).isEmpty();
    }

    @Test
    @Timeout(5)
    void AC_002_8_coalescesRefreshWhileDrainingAndStopsWhenEndedMidDrain() throws Exception {
        wireHealthyConnection();
        var account = UUID.randomUUID();
        var inFirstDrain = new CountDownLatch(1);
        var reconcileRanTwice = new CountDownLatch(1);
        releaseOnCleanup.add(inFirstDrain);
        releaseOnCleanup.add(reconcileRanTwice);
        var reconcileCalls = new AtomicInteger();
        var countCalls = new AtomicInteger();
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, Duration.ofMillis(1), created);
        when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(true);
        when(repository.unreadCounts(any())).thenAnswer(call -> {
            inFirstDrain.await();
            if (reconcileCalls.incrementAndGet() >= 2) {
                reconcileRanTwice.countDown();
            }
            return Map.of(account, 2L);
        });
        when(repository.count(account, true)).thenAnswer(call -> {
            if (countCalls.incrementAndGet() == 1) {
                inFirstDrain.countDown();
                reconcileRanTwice.await();
                return 1L;
            }
            service.onSessionEnded(new SessionEnded(account, WORKSPACE, "s1", SessionEnded.Reason.LOGOUT));
            return 1L;
        });

        service.subscribe(WORKSPACE, account, "s1");
        var emitter = created.get();

        assertThat(emitter.events.take()).contains("{\"count\":1}");
        assertThat(emitter.completed.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(countCalls.get()).isEqualTo(2);
        assertThat(emitter.events).isEmpty();
    }

    @Test
    @Timeout(5)
    void AC_002_8_autowiredConstructorSubscribesAndClosesListenerOnShutdown() throws Exception {
        var fake = wireHealthyConnection();
        var account = UUID.randomUUID();
        var counted = new CountDownLatch(1);
        when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(true);
        when(repository.count(account, true)).thenAnswer(call -> {
            counted.countDown();
            return 0L;
        });
        var service = new NotificationStreamServiceImpl(dataSource, tenant, repository, sessions, NEVER, NEVER);
        services.add(service);

        SseEmitter emitter = service.subscribe(WORKSPACE, account, "s1");

        assertThat(emitter).isNotNull();
        assertThat(counted.await(5, TimeUnit.SECONDS)).isTrue();
        service.shutdown();
        assertThat(fake.closed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @Timeout(5)
    void AC_002_8_subscribeAfterShutdownCompletesEmitter() throws Exception {
        wireHealthyConnection();
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, NEVER, created);
        service.shutdown();

        service.subscribe(WORKSPACE, UUID.randomUUID(), "s1");

        assertThat(created.get().completed.getCount()).isZero();
    }

    @Test
    @Timeout(5)
    void AC_002_8_subscribeRethrowsErrorFromCleanup() throws Exception {
        wireHealthyConnection();
        var emitter = new CapturingEmitter();
        emitter.completeError = new AssertionError("emitter error");
        var service = new NotificationStreamServiceImpl(
                dataSource, tenant, repository, sessions, NEVER, NEVER, timeout -> emitter);
        services.add(service);
        service.shutdown();

        assertThatThrownBy(() -> service.subscribe(WORKSPACE, UUID.randomUUID(), "s1"))
                .isInstanceOf(AssertionError.class)
                .hasMessage("emitter error");
    }

    @Test
    @Timeout(10)
    void AC_002_8_listenerReconnectsLogsOnceAndRefreshesStreams(CapturedOutput output) throws Exception {
        var dropConnection = new CountDownLatch(1);
        releaseOnCleanup.add(dropConnection);
        var first = FakeConnection.create();
        when(first.pgConnection.getNotifications(anyInt())).thenAnswer(call -> {
            dropConnection.await();
            throw new SQLException("dropped");
        });
        when(first.statement.execute("UNLISTEN *")).thenThrow(new SQLException("unlisten failed"));
        doThrow(new SQLException("close failed")).when(first.connection).close();
        var second = FakeConnection.create();
        var attempts = new AtomicInteger();
        when(dataSource.getConnection()).thenAnswer(call -> switch (attempts.incrementAndGet()) {
            case 1 -> first.connection;
            case 2 -> throw new SQLException("still down");
            default -> second.connection;
        });
        var account = UUID.randomUUID();
        var currentCount = new AtomicLong(1L);
        when(sessions.isLive("s1", WORKSPACE, account)).thenReturn(true);
        when(repository.count(account, true)).thenAnswer(call -> currentCount.get());
        var created = new AtomicReference<CapturingEmitter>();
        var service = service(NEVER, NEVER, created);

        service.subscribe(WORKSPACE, account, "s1");
        var emitter = created.get();
        assertThat(emitter.events.take()).contains("{\"count\":1}");

        currentCount.set(5L);
        dropConnection.countDown();
        assertThat(emitter.events.take()).contains("{\"count\":5}");

        assertThat(output.getAll()
                        .lines()
                        .filter(line -> line.contains("Notification listener lost its database connection"))
                        .count())
                .isEqualTo(1);
        assertThat(output.getAll())
                .contains("(SQLException); retrying")
                .doesNotContain("dropped", "still down", "unlisten failed", "close failed");
    }

    @Test
    @Timeout(5)
    void AC_002_8_listenerStopsWhenInterruptedDuringPauseAndSubscribePreservesInterrupt() throws Exception {
        var badConnection = mock(Connection.class);
        var badStatement = mock(Statement.class);
        var listenerThread = new AtomicReference<Thread>();
        var listenerInterrupted = new CountDownLatch(1);
        when(dataSource.getConnection()).thenReturn(badConnection);
        when(badConnection.createStatement()).thenReturn(badStatement);
        when(badStatement.execute("LISTEN notification_changed")).thenThrow(new SQLException("listen failed"));
        doAnswer(call -> {
                    listenerThread.set(Thread.currentThread());
                    Thread.currentThread().interrupt();
                    listenerInterrupted.countDown();
                    return null;
                })
                .when(badConnection)
                .close();
        var emitter = new CapturingEmitter();
        var service =
                new NotificationStreamServiceImpl(dataSource, tenant, repository, sessions, NEVER, NEVER, timeout -> {
                    Thread.currentThread().interrupt();
                    return emitter;
                });
        services.add(service);

        try {
            service.subscribe(WORKSPACE, UUID.randomUUID(), "s1");
            assertThat(Thread.interrupted()).isTrue();
            assertThat(listenerInterrupted.await(5, TimeUnit.SECONDS)).isTrue();
            listenerThread.get().join(5_000);
            assertThat(listenerThread.get().isAlive()).isFalse();
            verify(dataSource, times(1)).getConnection();
        } finally {
            Thread.interrupted();
        }
    }

    private static final class FakeConnection {
        final Connection connection = mock(Connection.class);
        final PGConnection pgConnection = mock(PGConnection.class);
        final Statement statement = mock(Statement.class);
        final BlockingQueue<PGNotification[]> notifications = new LinkedBlockingQueue<>();
        final CountDownLatch closed = new CountDownLatch(1);

        static FakeConnection create() throws SQLException {
            var fake = new FakeConnection();
            when(fake.connection.createStatement()).thenReturn(fake.statement);
            when(fake.connection.unwrap(PGConnection.class)).thenReturn(fake.pgConnection);
            when(fake.pgConnection.getNotifications(anyInt()))
                    .thenAnswer(call -> fake.notifications.poll(20, TimeUnit.MILLISECONDS));
            doAnswer(call -> {
                        fake.closed.countDown();
                        return null;
                    })
                    .when(fake.connection)
                    .close();
            return fake;
        }
    }

    private static final class CapturingEmitter extends SseEmitter {
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();
        final CountDownLatch completed = new CountDownLatch(1);
        final AtomicReference<Runnable> completionCallback = new AtomicReference<>();
        final AtomicReference<Runnable> timeoutCallback = new AtomicReference<>();
        final AtomicReference<Consumer<Throwable>> errorCallback = new AtomicReference<>();
        volatile IOException nextSendFailure;
        volatile RuntimeException completeRuntimeFailure;
        volatile Error completeError;
        volatile boolean fireCompletionOnRegister;

        CapturingEmitter() {
            super(60_000L);
        }

        @Override
        public void onCompletion(Runnable callback) {
            completionCallback.set(callback);
            if (fireCompletionOnRegister) {
                callback.run();
            }
        }

        @Override
        public void onTimeout(Runnable callback) {
            timeoutCallback.set(callback);
        }

        @Override
        public void onError(Consumer<Throwable> callback) {
            errorCallback.set(callback);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            IOException failure = nextSendFailure;
            if (failure != null) {
                nextSendFailure = null;
                throw failure;
            }
            var text = new StringBuilder();
            builder.build().forEach(part -> text.append(part.getData()));
            events.add(text.toString());
        }

        @Override
        public void complete() {
            completed.countDown();
            if (completeError != null) {
                throw completeError;
            }
            if (completeRuntimeFailure != null) {
                throw completeRuntimeFailure;
            }
        }
    }
}
