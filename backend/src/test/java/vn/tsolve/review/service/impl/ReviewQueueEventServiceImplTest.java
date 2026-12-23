package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.service.ReviewWorkspaceAccess;

@Timeout(15)
class ReviewQueueEventServiceImplTest {

    private static final UUID WORKSPACE = new UUID(0, 1);
    private static final UUID PROJECT = new UUID(0, 2);

    private final Map<Thread, BlockingQueue<PGNotification>> listening = new ConcurrentHashMap<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private final AtomicReference<String> barrierToken = new AtomicReference<>();
    private ReviewQueueEventServiceImpl service;
    private Connection connection;
    private Statement statement;
    private PreparedStatement prepared;
    private DataSource dataSource;
    private TenantScope tenant;

    @AfterEach
    void stop() {
        release.countDown();
        if (service != null) {
            service.shutdown();
        }
    }

    /** Records what it was sent; when {@code blocking}, a send never returns until the test releases it. */
    private final class FakeEmitter extends SseEmitter {
        private final boolean blocking;
        private final List<String> sent = new CopyOnWriteArrayList<>();
        private final BlockingQueue<String> arrived = new LinkedBlockingQueue<>();
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch completed = new CountDownLatch(1);
        private boolean failOnRelease;
        private Error error;
        private Predicate<String> failWhen = event -> false;
        private Consumer<String> onSend = event -> {};
        private boolean runTimeoutOnRegister;
        private RuntimeException completeFailure;
        private Runnable completionCallback = () -> {};

        FakeEmitter(boolean blocking) {
            super(0L);
            this.blocking = blocking;
        }

        @Override
        public synchronized void send(SseEventBuilder builder) throws IOException {
            entered.countDown();
            if (error != null) {
                throw error;
            }
            if (blocking) {
                try {
                    if (!release.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("test send timed out");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException(interrupted);
                }
                if (failOnRelease) {
                    throw new IOException("test socket closed");
                }
            }
            StringBuilder joined = new StringBuilder();
            builder.build().forEach(data -> joined.append(data.getData()));
            String payload = joined.toString();
            if (failWhen.test(payload)) {
                throw new IOException("test send failed");
            }
            sent.add(payload);
            arrived.add(payload);
            onSend.accept(payload);
        }

        @Override
        public void onCompletion(Runnable callback) {
            completionCallback = callback;
            super.onCompletion(callback);
        }

        @Override
        public void onTimeout(Runnable callback) {
            super.onTimeout(callback);
            if (runTimeoutOnRegister) {
                callback.run();
            }
        }

        @Override
        public void complete() {
            completed.countDown();
            if (completeFailure != null) {
                throw completeFailure;
            }
            super.complete();
        }

        void awaitSent(Predicate<List<String>> condition) throws InterruptedException {
            while (!condition.test(sent)) {
                arrived.take();
            }
        }
    }

    @Test
    void edge10_aBlockedStreamDoesNotDelayAnotherStreamsEvent_AC_012_2() throws Exception {
        var slow = new FakeEmitter(true);
        var fast = new FakeEmitter(false);
        var emitters = new CopyOnWriteArrayList<>(List.of(slow, fast));
        service = serviceWith(emitters);

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        assertThat(slow.entered.await(5, TimeUnit.SECONDS)).isTrue();
        service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT));
        notifyListeners(PROJECT.toString());

        fast.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));
        assertThat(fast.sent).anyMatch(s -> s.contains(PROJECT.toString()));
        assertThat(slow.sent).isEmpty();
    }

    @Test
    void addedProjectGetsQueueChangedAtTheHeartbeat_AC_012_2_BUG_174() throws Exception {
        UUID added = new UUID(0, 5);
        var managed = new AtomicReference<>(Set.of(PROJECT));
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> Optional.of(managed.get()));
        var emitter = new FakeEmitter(false);
        service = serviceWith(List.of(emitter), Optional.of(access), Duration.ofMillis(50));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        emitter.awaitSent(list -> heartbeatCount(list) > 0);

        managed.set(Set.of(PROJECT, added));
        emitter.awaitSent(list -> list.stream().anyMatch(s -> s.contains(added.toString())));
        int beats = heartbeatCount(emitter.sent);
        emitter.awaitSent(list -> heartbeatCount(list) >= beats + 2);
        assertThat(emitter.sent.stream().filter(s -> s.contains(added.toString())))
                .hasSize(1);
        assertThat(emitter.sent).noneMatch(s -> s.contains(PROJECT.toString()));
    }

    @Test
    void subscribeFailureAfterAddRemovesTheSubscription_BUG_177() throws Exception {
        service = serviceWith(List.of(new FakeEmitter(false)), Optional.empty(), Duration.ZERO);
        assertThatThrownBy(() -> service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(connection, timeout(10_000)).close();
    }

    @Test
    void joiningSubscriptionHasOneFiveSecondWaitBudget_BUG_177() throws Exception {
        service = serviceWith(List.of(new FakeEmitter(false), new FakeEmitter(false)));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        var interrupted = new CountDownLatch(1);
        when(dataSource.getConnection()).thenAnswer(call -> {
            try {
                release.await();
                return connection;
            } catch (InterruptedException cancellation) {
                interrupted.countDown();
                throw new SQLException(cancellation);
            }
        });

        long started = System.nanoTime();
        service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT));
        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .isBetween(Duration.ofSeconds(4), Duration.ofSeconds(6));
        assertThat(interrupted.await(1, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void joinBarrierFailureRemovesOnlyTheJoiningSubscription_BUG_177() throws Exception {
        var original = new FakeEmitter(false);
        service = serviceWith(List.of(original, new FakeEmitter(false)));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        when(dataSource.getConnection()).thenThrow(new SQLException("barrier unavailable"));

        assertThatThrownBy(() -> service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT)))
                .isInstanceOf(IllegalStateException.class);
        // The original stream still receives events and owns the listener.
        verify(connection, never()).close();
        notifyListeners(PROJECT.toString());
        original.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));
        original.completionCallback.run();
        verify(connection, timeout(10_000)).close();
    }

    @Test
    void projectGrantedMidStreamReceivesEvents_AC_012_2_BUG_172() throws Exception {
        UUID second = new UUID(0, 5);
        var managed = new AtomicReference<>(Set.of(PROJECT));
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> Optional.of(managed.get()));
        var emitter = new FakeEmitter(false);
        service = serviceWith(List.of(emitter), Optional.of(access), Duration.ofMillis(50));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        emitter.awaitSent(list -> heartbeatCount(list) > 0);

        int beats = heartbeatCount(emitter.sent);
        managed.set(Set.of(PROJECT, second));
        emitter.awaitSent(list -> heartbeatCount(list) >= beats + 2);
        notifyListeners(second.toString());
        notifyListeners(PROJECT.toString());
        emitter.awaitSent(list -> list.stream().anyMatch(s -> s.contains(second.toString()))
                && list.stream().anyMatch(s -> s.contains(PROJECT.toString())));

        managed.set(Set.of());
        assertThat(emitter.completed.await(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void drainRecoversAfterAnUnexpectedError_BUG_173() throws Exception {
        var broken = new FakeEmitter(false);
        broken.error = new AssertionError("unexpected send failure");
        var healthy = new FakeEmitter(false);
        service = serviceWith(List.of(broken, healthy));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT));
        assertThat(broken.completed.await(10, TimeUnit.SECONDS)).isTrue();
        notifyListeners(PROJECT.toString());
        healthy.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));
    }

    @Test
    void sendPoolSaturatedByStuckStreamsLosesNoEventAndDoesNotBlockHeartbeats_AC_012_2() throws Exception {
        var emitters = new CopyOnWriteArrayList<FakeEmitter>();
        for (int i = 0; i < 4; i++) {
            var blocked = new FakeEmitter(true);
            blocked.failOnRelease = true;
            emitters.add(blocked);
        }
        var healthy = new FakeEmitter(false);
        emitters.add(healthy);
        emitters.add(new FakeEmitter(false));
        var access = mock(ReviewWorkspaceAccess.class);
        var checked = new CountDownLatch(1);
        when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> {
            if (new UUID(0, 20).equals(call.getArgument(0))) {
                checked.countDown();
            }
            return Optional.of(Set.of(PROJECT));
        });
        service = serviceWith(emitters, Optional.of(access), Duration.ofMillis(50));
        for (int i = 0; i < 4; i++) {
            service.subscribe(WORKSPACE, new UUID(0, 10 + i), Set.of(PROJECT));
            assertThat(emitters.get(i).entered.await(1, TimeUnit.SECONDS)).isTrue();
        }
        service.subscribe(WORKSPACE, new UUID(0, 20), Set.of(PROJECT));
        notifyListeners(PROJECT.toString());
        long started = System.nanoTime();
        // Its barrier is behind the project notification, proving listener dispatch also remained responsive.
        service.subscribe(WORKSPACE, new UUID(0, 21), Set.of(PROJECT));
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(1));
        assertThat(checked.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(healthy.sent).isEmpty();

        release.countDown();
        healthy.awaitSent(
                list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())) && heartbeatCount(list) > 0);
        for (int i = 0; i < 4; i++) {
            assertThat(emitters.get(i).completed.await(1, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void publicConstructorOpensRealSseEmitter() throws Exception {
        initDatabase();
        service = new ReviewQueueEventServiceImpl(dataSource, tenant, Optional.empty(), Duration.ofHours(1));

        SseEmitter emitter = service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));

        assertThat(emitter).isNotNull();
        assertThat(emitter.getTimeout()).isEqualTo(Duration.ofMinutes(30).toMillis());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sendsHeartbeatsWithoutWorkspaceAccessOrOnTransientAccessFailure(boolean withFailingAccess) throws Exception {
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(any(UUID.class))).thenThrow(new RuntimeException("transient db failure"));
        var emitter = new FakeEmitter(false);
        service = serviceWith(
                List.of(emitter), withFailingAccess ? Optional.of(access) : Optional.empty(), Duration.ofMillis(20));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));

        emitter.awaitSent(list -> heartbeatCount(list) > 0);
        assertThat(emitter.completed.getCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("closingAccessModes")
    void closesStreamWhenAccessCheckRejectsErrorsOrHitsShutdown(AccessSetup configure) throws Exception {
        var emitter = new FakeEmitter(false);
        var access = mock(ReviewWorkspaceAccess.class);
        configure.apply(this, emitter, access);
        service = serviceWith(List.of(emitter), Optional.of(access), Duration.ofMillis(25));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));

        assertThat(emitter.completed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    @FunctionalInterface
    private interface AccessSetup {
        void apply(ReviewQueueEventServiceImplTest test, FakeEmitter emitter, ReviewWorkspaceAccess access);
    }

    private static Stream<Arguments> closingAccessModes() {
        return Stream.of(
                Arguments.of((AccessSetup) (test, emitter, access) ->
                        when(access.managedProjectIds(any(UUID.class))).thenReturn(Optional.empty())),
                Arguments.of((AccessSetup) (test, emitter, access) ->
                        when(access.managedProjectIds(any(UUID.class))).thenThrow(new AssertionError("boom"))),
                Arguments.of((AccessSetup) (test, emitter, access) -> {
                    emitter.completeFailure = new IllegalStateException("already gone");
                    var calls = new AtomicInteger();
                    when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> {
                        if (calls.incrementAndGet() >= 2) {
                            test.service.shutdown();
                        }
                        return Optional.of(Set.of(PROJECT));
                    });
                }));
    }

    @Test
    void handlesEndedSubscriptionDuringOpenAndDuplicateEnd() throws Exception {
        var emitter = new FakeEmitter(false);
        emitter.runTimeoutOnRegister = true;
        service = serviceWith(List.of(emitter));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        emitter.completionCallback.run();

        verify(connection, timeout(5_000)).close();
        assertThat(emitter.sent).isEmpty();
    }

    @Test
    void skipsProjectAndHeartbeatEnqueueWhenEndedDuringAccessCheck() throws Exception {
        UUID added = new UUID(0, 5);
        var emitter = new FakeEmitter(false);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> {
            emitter.completionCallback.run();
            return Optional.of(Set.of(PROJECT, added));
        });
        service = serviceWith(List.of(emitter), Optional.of(access), Duration.ofMillis(25));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));

        verify(connection, timeout(5_000)).close();
        assertThat(emitter.sent).noneMatch(s -> s.contains(added.toString()) || s.contains(":hb"));
    }

    @Test
    void stopsDrainLoopWhenEndedDuringSend() throws Exception {
        var emitter = new FakeEmitter(false);
        emitter.onSend = payload -> {
            if (payload.contains(":open")) {
                emitter.completionCallback.run();
            }
        };
        service = serviceWith(List.of(emitter));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));

        verify(connection, timeout(5_000)).close();
        assertThat(emitter.sent).singleElement().asString().contains(":open");
    }

    @ParameterizedTest
    @MethodSource("failingSendCases")
    void closesStreamWhenHeartbeatOrProjectSendFails(
            String failingToken, Consumer<ReviewQueueEventServiceImplTest> trigger) throws Exception {
        var emitter = new FakeEmitter(false);
        emitter.failWhen = payload -> payload.contains(failingToken);
        service = serviceWith(List.of(emitter), Optional.empty(), Duration.ofMillis(25));

        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        emitter.awaitSent(list -> list.stream().anyMatch(s -> s.contains(":open")));
        trigger.accept(this);

        assertThat(emitter.completed.await(5, TimeUnit.SECONDS)).isTrue();
    }

    private static Stream<Arguments> failingSendCases() {
        return Stream.of(
                Arguments.of(":hb", (Consumer<ReviewQueueEventServiceImplTest>) test -> {}),
                Arguments.of(PROJECT.toString(), (Consumer<ReviewQueueEventServiceImplTest>)
                        test -> test.notifyListeners(PROJECT.toString())));
    }

    @Test
    void skipsQueuedProjectRevokedBeforeDrainSendsIt() throws Exception {
        UUID blockedAccount = new UUID(0, 3);
        UUID replacement = new UUID(0, 6);
        var blocked = new FakeEmitter(true);
        var observer = new FakeEmitter(false);
        var managed = new AtomicReference<>(Set.of(PROJECT));
        var updatedCount = new CountDownLatch(2);
        var access = mock(ReviewWorkspaceAccess.class);
        when(access.managedProjectIds(any(UUID.class))).thenAnswer(call -> {
            Set<UUID> current = managed.get();
            if (blockedAccount.equals(call.getArgument(0)) && current.contains(replacement)) {
                updatedCount.countDown();
            }
            return Optional.of(current);
        });
        service = serviceWith(List.of(blocked, observer), Optional.of(access), Duration.ofMillis(25));

        service.subscribe(WORKSPACE, blockedAccount, Set.of(PROJECT));
        assertThat(blocked.entered.await(5, TimeUnit.SECONDS)).isTrue();
        service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT));
        notifyListeners(PROJECT.toString());
        observer.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));

        managed.set(Set.of(replacement));
        assertThat(updatedCount.await(5, TimeUnit.SECONDS)).isTrue();
        release.countDown();

        blocked.awaitSent(list -> list.stream().anyMatch(s -> s.contains(replacement.toString())));
        assertThat(blocked.sent).noneMatch(s -> s.contains(PROJECT.toString()));
    }

    @ParameterizedTest
    @MethodSource("interruptedSubscribeCases")
    void interruptedSubscribeCleansUpAndRestoresInterruptStatus(InterruptSetup setup) throws Exception {
        Thread caller = Thread.currentThread();
        setup.prepare(this, caller);

        try {
            assertThatThrownBy(() -> service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Review Queue subscription interrupted")
                    .hasCauseInstanceOf(InterruptedException.class);
            assertThat(Thread.interrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @FunctionalInterface
    private interface InterruptSetup {
        void prepare(ReviewQueueEventServiceImplTest test, Thread caller) throws Exception;
    }

    private static Stream<Arguments> interruptedSubscribeCases() {
        return Stream.of(
                Arguments.of((InterruptSetup) (test, caller) -> {
                    test.service = test.serviceWith(List.of(test.new FakeEmitter(false)));
                    when(test.dataSource.getConnection()).thenAnswer(call -> {
                        caller.interrupt();
                        try {
                            test.release.await();
                            return test.connection;
                        } catch (InterruptedException interrupted) {
                            throw new SQLException(interrupted);
                        }
                    });
                }),
                Arguments.of((InterruptSetup) (test, caller) -> {
                    test.service = test.serviceWith(List.of(test.new FakeEmitter(false), test.new FakeEmitter(false)));
                    test.service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
                    when(test.prepared.execute()).thenAnswer(call -> {
                        caller.interrupt();
                        return true;
                    });
                }));
    }

    @Test
    void ignoresNullMalformedUnwatchedAndPreJoinNotifications() throws Exception {
        UUID unwatched = new UUID(0, 99);
        var first = new FakeEmitter(false);
        var second = new FakeEmitter(false);
        service = serviceWith(List.of(first, second));
        service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
        first.awaitSent(list -> list.stream().anyMatch(s -> s.contains(":open")));

        notifyListeners(null);
        notifyListeners("not-a-uuid");
        notifyListeners(unwatched.toString());
        when(prepared.execute()).thenAnswer(call -> {
            notifyListeners(PROJECT.toString());
            first.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));
            notifyListeners(barrierToken.get());
            return true;
        });

        service.subscribe(WORKSPACE, new UUID(0, 4), Set.of(PROJECT));
        second.awaitSent(list -> list.stream().anyMatch(s -> s.contains(":open")));
        notifyListeners(PROJECT.toString());
        second.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));

        assertThat(first.sent).noneMatch(s -> s.contains(unwatched.toString()));
        assertThat(second.sent.stream().filter(s -> s.contains(PROJECT.toString())))
                .hasSize(1);
    }

    @Test
    void reconnectsAfterDatabaseFailuresAndResyncsEveryWatchedProject() throws Exception {
        var emitter = new FakeEmitter(false);
        service = serviceWith(List.of(emitter));
        var failingConn = mock(Connection.class);
        var failingStmt = mock(Statement.class);
        when(failingConn.createStatement()).thenReturn(failingStmt);
        when(failingStmt.execute(anyString())).thenThrow(new SQLException("listen failed"));
        doThrow(new SQLException("close failed")).when(failingConn).close();

        var released = new CountDownLatch(1);
        when(statement.execute(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            if (sql.startsWith("LISTEN")) {
                listening.put(Thread.currentThread(), new LinkedBlockingQueue<>());
                return false;
            }
            listening.remove(Thread.currentThread());
            throw new SQLException("unlisten failed");
        });
        doAnswer(call -> {
                    released.countDown();
                    return null;
                })
                .when(connection)
                .close();

        var attempts = new AtomicInteger();
        when(dataSource.getConnection()).thenAnswer(call -> {
            int attempt = attempts.incrementAndGet();
            if (attempt == 1) {
                throw new SQLException("pool down");
            }
            if (attempt == 2) {
                return failingConn;
            }
            return connection;
        });

        Logger logger = (Logger) LoggerFactory.getLogger(ReviewQueueEventServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            service.subscribe(WORKSPACE, new UUID(0, 3), Set.of(PROJECT));
            emitter.awaitSent(list -> list.stream().anyMatch(s -> s.contains(PROJECT.toString())));
            service.shutdown();
            assertThat(released.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(events.list).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                    .contains("IllegalStateException")
                    .doesNotContain("pool down"));
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    private static int heartbeatCount(List<String> sent) {
        return (int) sent.stream().filter(s -> s.contains(":hb")).count();
    }

    private ReviewQueueEventServiceImpl serviceWith(List<FakeEmitter> emitters) throws Exception {
        return serviceWith(emitters, Optional.empty(), Duration.ofHours(1));
    }

    private ReviewQueueEventServiceImpl serviceWith(
            List<FakeEmitter> emitters, Optional<ReviewWorkspaceAccess> access, Duration heartbeat) throws Exception {
        initDatabase();
        var next = new AtomicInteger();
        return new ReviewQueueEventServiceImpl(
                dataSource, tenant, access, heartbeat, timeout -> emitters.get(next.getAndIncrement()));
    }

    private void initDatabase() throws Exception {
        connection = mock(Connection.class);
        var pg = mock(PGConnection.class);
        statement = mock(Statement.class);
        prepared = mock(PreparedStatement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            if (sql.startsWith("LISTEN")) {
                listening.put(Thread.currentThread(), new LinkedBlockingQueue<>());
            } else if (sql.startsWith("UNLISTEN")) {
                listening.remove(Thread.currentThread());
            }
            return false;
        });
        when(connection.prepareStatement(anyString())).thenReturn(prepared);
        when(connection.unwrap(PGConnection.class)).thenReturn(pg);
        doAnswer(call -> {
                    barrierToken.set(call.getArgument(1));
                    return null;
                })
                .when(prepared)
                .setString(eq(2), anyString());
        // the join barrier's own NOTIFY comes back through the LISTEN connection
        when(prepared.execute()).thenAnswer(call -> {
            notifyListeners(barrierToken.get());
            return true;
        });
        when(pg.getNotifications(anyInt())).thenAnswer(call -> {
            BlockingQueue<PGNotification> queue = listening.get(Thread.currentThread());
            if (queue == null) {
                return null;
            }
            PGNotification next = queue.poll(50, TimeUnit.MILLISECONDS);
            return next == null ? null : new PGNotification[] {next};
        });
        dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        tenant = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return WORKSPACE;
            }

            @Override
            public <T> T runIn(UUID workspaceId, Supplier<T> work) {
                return work.get();
            }
        };
    }

    private void notifyListeners(String parameter) {
        listening.values().forEach(queue -> queue.add(notification(parameter)));
    }

    private static PGNotification notification(String parameter) {
        var notification = mock(PGNotification.class);
        when(notification.getParameter()).thenReturn(parameter);
        return notification;
    }
}
