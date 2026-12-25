package vn.tsolve.notification.service.impl;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongFunction;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.util.LiveStreamEmitters;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.session.SessionEnded;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationStreamService;

/**
 * The unread-count streams of this replica (AC-002.7, AC-002.8). One LISTEN connection per Workspace carries the change
 * signals of every web or worker process; a periodic recount corrects a signal that never arrived (D4). Each stream
 * has one serialized sender, so an older count cannot overtake a newer one. A stream ends with its session (D3).
 */
@Service
public class NotificationStreamServiceImpl implements NotificationStreamService {

    public static final Duration DEFAULT_HEARTBEAT = Duration.ofSeconds(25);

    private static final Logger LOG = LoggerFactory.getLogger(NotificationStreamServiceImpl.class);
    private static final String EVENT = "unread-count";
    private static final long EMITTER_TIMEOUT_MS = Duration.ofMinutes(30).toMillis();
    private static final int POLL_MS = 500;
    private static final long RETRY_MS = 2_000;
    private static final long LISTEN_WAIT_MS = 5_000;
    private static final int SEND_THREADS = 4;

    private final DataSource dataSource;
    private final TenantContext tenant;
    private final NotificationRepository repository;
    private final SessionStatusService sessions;
    private final LongFunction<SseEmitter> emitters;
    private final Object lock = new Object();
    private final Map<UUID, Listener> listeners = new HashMap<>();
    private final Set<Subscription> subscriptions = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService timers = Executors.newScheduledThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "notification-stream-timer");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService sends = Executors.newFixedThreadPool(SEND_THREADS, runnable -> {
        Thread thread = new Thread(runnable, "notification-stream-send-" + SEND_COUNT.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private static final AtomicInteger SEND_COUNT = new AtomicInteger();

    @Autowired
    public NotificationStreamServiceImpl(
            DataSource dataSource,
            TenantContext tenant,
            NotificationRepository repository,
            SessionStatusService sessions,
            @Value("${tsolve.notification.stream.heartbeat:PT25S}") Duration heartbeat,
            @Value("${tsolve.notification.stream.reconcile:PT2S}") Duration reconcile) {
        this(dataSource, tenant, repository, sessions, heartbeat, reconcile, LiveStreamEmitters::open);
    }

    /** For a test that needs to see what an emitter was sent. */
    public NotificationStreamServiceImpl(
            DataSource dataSource,
            TenantContext tenant,
            NotificationRepository repository,
            SessionStatusService sessions,
            Duration heartbeat,
            Duration reconcile,
            LongFunction<SseEmitter> emitters) {
        this.dataSource = dataSource;
        this.tenant = tenant;
        this.repository = repository;
        this.sessions = sessions;
        this.emitters = emitters;
        timers.scheduleWithFixedDelay(
                this::heartbeatAll, heartbeat.toMillis(), heartbeat.toMillis(), TimeUnit.MILLISECONDS);
        timers.scheduleWithFixedDelay(
                this::reconcileAll, reconcile.toMillis(), reconcile.toMillis(), TimeUnit.MILLISECONDS);
    }

    @Override
    public SseEmitter subscribe(UUID workspaceId, UUID accountId, String sessionId) {
        var subscription = new Subscription(workspaceId, accountId, sessionId, emitters.apply(EMITTER_TIMEOUT_MS));
        subscription.emitter.onCompletion(() -> subscription.end(false));
        subscription.emitter.onTimeout(() -> subscription.end(false));
        subscription.emitter.onError(error -> subscription.end(false));
        try {
            Listener listener;
            synchronized (lock) {
                listener = listeners.get(workspaceId);
                boolean fresh = listener == null;
                if (fresh) {
                    listener = new Listener(workspaceId);
                    listeners.put(workspaceId, listener);
                }
                listener.subscriptions.add(subscription);
                subscription.listener = listener;
                subscriptions.add(subscription);
                if (fresh) {
                    listener.start();
                }
            }
            // LISTEN is established before the first count is read, so a change in between is signalled
            listener.awaitListening();
            subscription.refresh();
            return subscription.emitter;
        } catch (RuntimeException | Error failure) {
            subscription.end(false);
            throw failure;
        }
    }

    /** A logout or expiry seen by this replica closes its streams at once; other replicas are caught by the recheck. */
    @EventListener
    void onSessionEnded(SessionEnded ended) {
        for (Subscription subscription : subscriptions) {
            if (subscription.sessionId.equals(ended.sessionId())) {
                subscription.end(true);
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        timers.shutdownNow();
        subscriptions.forEach(subscription -> subscription.end(true));
        sends.shutdownNow();
        synchronized (lock) {
            listeners.values().forEach(Listener::close);
            listeners.clear();
        }
    }

    private void heartbeatAll() {
        subscriptions.forEach(Subscription::heartbeat);
    }

    private void reconcileAll() {
        List<Listener> current;
        synchronized (lock) {
            current = List.copyOf(listeners.values());
        }
        for (Listener listener : current) {
            try {
                listener.reconcile();
            } catch (RuntimeException failure) {
                // no id and no message: only the kind of failure
                LOG.warn(
                        "Notification count recheck failed ({})",
                        failure.getClass().getSimpleName());
            }
        }
    }

    private void unsubscribe(Subscription subscription) {
        synchronized (lock) {
            Listener listener = subscription.listener;
            if (listener != null && listener.subscriptions.remove(subscription) && listener.subscriptions.isEmpty()) {
                if (listeners.get(listener.workspaceId) == listener) {
                    listeners.remove(listener.workspaceId);
                }
                listener.close();
            }
        }
    }

    /** One open stream. Pending work is flags; the shared send pool drains them one at a time per stream. */
    private final class Subscription {
        private final UUID workspaceId;
        private final UUID accountId;
        private final String sessionId;
        private final SseEmitter emitter;
        private volatile Listener listener;
        private volatile Long lastSent;
        private boolean ended;
        private boolean dirty;
        private boolean beat;
        private boolean draining;

        Subscription(UUID workspaceId, UUID accountId, String sessionId, SseEmitter emitter) {
            this.workspaceId = workspaceId;
            this.accountId = accountId;
            this.sessionId = sessionId;
            this.emitter = emitter;
        }

        /** The count may have changed: reread it and send it if it differs from the last one sent. */
        void refresh() {
            synchronized (this) {
                if (ended) {
                    return;
                }
                dirty = true;
            }
            schedule();
        }

        void heartbeat() {
            synchronized (this) {
                if (ended) {
                    return;
                }
                beat = true;
            }
            schedule();
        }

        private void schedule() {
            synchronized (this) {
                if (draining || ended) {
                    return;
                }
                draining = true;
            }
            try {
                sends.execute(this::drain);
            } catch (RejectedExecutionException shuttingDown) {
                end(true);
            }
        }

        private void drain() {
            try {
                while (true) {
                    boolean recount;
                    boolean comment;
                    synchronized (this) {
                        if (ended || (!dirty && !beat)) {
                            draining = false;
                            return;
                        }
                        recount = dirty;
                        comment = beat;
                        dirty = false;
                        beat = false;
                    }
                    if (comment && (!live() || !send(SseEmitter.event().comment("hb")))) {
                        return;
                    }
                    if (recount && !sendCountIfChanged()) {
                        return;
                    }
                }
            } catch (Throwable unexpected) {
                end(true);
                throw unexpected;
            }
        }

        /** False when the stream ended while sending. */
        private boolean sendCountIfChanged() {
            Long count;
            try {
                count = tenant.runIn(workspaceId, () -> repository.count(accountId, true));
            } catch (RuntimeException failure) {
                // keep the stream and the last count; the next recount retries
                LOG.warn(
                        "Notification count read failed ({})",
                        failure.getClass().getSimpleName());
                return true;
            }
            if (count.equals(lastSent)) {
                return true;
            }
            if (!live()) {
                return false;
            }
            if (!send(SseEmitter.event().name(EVENT).data("{\"count\":" + count + "}"))) {
                return false;
            }
            lastSent = count;
            return true;
        }

        /** Checks the session the stream was opened with; an unreadable store counts as ended (fail closed). */
        private boolean live() {
            boolean live;
            try {
                live = sessions.isLive(sessionId, workspaceId, accountId);
            } catch (RuntimeException failure) {
                live = false;
            }
            if (!live) {
                end(true);
            }
            return live;
        }

        private boolean send(SseEmitter.SseEventBuilder event) {
            try {
                emitter.send(event);
                return true;
            } catch (IOException clientGone) {
                // Tomcat reports the lost connection itself; completing here too races with it (BUG-583)
                end(false);
                return false;
            } catch (RuntimeException failure) {
                end(true);
                return false;
            }
        }

        void end(boolean complete) {
            synchronized (this) {
                if (ended) {
                    return;
                }
                ended = true;
            }
            subscriptions.remove(this);
            unsubscribe(this);
            if (complete) {
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                    // the client is already gone
                }
            }
        }
    }

    /** One LISTEN connection for a Workspace while at least one stream is open; its thread owns the connection. */
    private final class Listener implements Runnable {
        private final UUID workspaceId;
        private final CopyOnWriteArrayList<Subscription> subscriptions = new CopyOnWriteArrayList<>();
        private final CountDownLatch listening = new CountDownLatch(1);
        private volatile boolean closed;
        private Connection connection;
        private boolean reopened;
        private boolean failing;

        Listener(UUID workspaceId) {
            this.workspaceId = workspaceId;
        }

        void start() {
            Thread thread = new Thread(this, "notification-listener");
            thread.setDaemon(true);
            thread.start();
        }

        void awaitListening() {
            try {
                listening.await(LISTEN_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        void close() {
            closed = true;
        }

        /** D4: one query for every Account with a stream here; a stream whose last count differs rereads it. */
        void reconcile() {
            Set<UUID> accounts = new HashSet<>();
            subscriptions.forEach(subscription -> accounts.add(subscription.accountId));
            if (accounts.isEmpty()) {
                return;
            }
            Map<UUID, Long> counts = tenant.runIn(workspaceId, () -> repository.unreadCounts(accounts));
            for (Subscription subscription : subscriptions) {
                Long sent = subscription.lastSent;
                if (sent == null || !sent.equals(counts.get(subscription.accountId))) {
                    subscription.refresh();
                }
            }
        }

        @Override
        public void run() {
            while (!closed) {
                try {
                    if (connection == null) {
                        connect();
                    }
                    if (reopened) {
                        reopened = false;
                        failing = false;
                        // signals may have been missed while disconnected: every stream rereads its count
                        subscriptions.forEach(Subscription::refresh);
                    }
                    PGNotification[] received =
                            connection.unwrap(PGConnection.class).getNotifications(POLL_MS);
                    if (received != null) {
                        for (PGNotification notification : received) {
                            dispatch(notification.getParameter());
                        }
                    }
                } catch (SQLException | RuntimeException e) {
                    fail(e);
                    pause();
                }
            }
            release();
        }

        private void connect() throws SQLException {
            Connection opened = tenant.runIn(workspaceId, () -> {
                try {
                    return dataSource.getConnection();
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            });
            try (Statement statement = opened.createStatement()) {
                statement.execute("LISTEN " + NotificationSignalServiceImpl.CHANNEL);
            } catch (SQLException | RuntimeException e) {
                closeQuietly(opened);
                throw e;
            }
            connection = opened;
            listening.countDown();
        }

        private void fail(Exception e) {
            if (!failing) {
                failing = true;
                LOG.warn(
                        "Notification listener lost its database connection ({}); retrying",
                        e.getClass().getSimpleName());
            }
            release();
            reopened = true;
        }

        private void pause() {
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                closed = true;
            }
        }

        private void release() {
            Connection old = connection;
            connection = null;
            if (old != null) {
                try (Statement statement = old.createStatement()) {
                    statement.execute("UNLISTEN *");
                } catch (SQLException | RuntimeException ignored) {
                    // the connection is closed next either way
                }
                closeQuietly(old);
            }
        }

        /** The payload is Account ids; anything else is ignored. */
        private void dispatch(String payload) {
            if (payload == null) {
                return;
            }
            Set<UUID> changed = new HashSet<>();
            for (String id : payload.split(",")) {
                try {
                    changed.add(UUID.fromString(id.trim()));
                } catch (IllegalArgumentException notAnId) {
                    // skip it
                }
            }
            for (Subscription subscription : subscriptions) {
                if (changed.contains(subscription.accountId)) {
                    subscription.refresh();
                }
            }
        }
    }

    private static void closeQuietly(Connection connection) {
        try {
            connection.close();
        } catch (SQLException ignored) {
            // nothing left to release
        }
    }
}
