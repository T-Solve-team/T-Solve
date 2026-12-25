package vn.tsolve.worker.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.server.BackgroundJobServer;
import org.jobrunr.server.BackgroundJobServerConfiguration;
import org.jobrunr.server.JobActivator;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.storage.sql.postgres.PostgresStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.springframework.context.SmartLifecycle;

/** Owns a private Jobs pool so Spring cannot select it as the business DataSource. */
public class JobRunrRuntime implements SmartLifecycle, AutoCloseable {
    private final HikariDataSource pool;
    private final StorageProvider storage;
    private final JobRequestScheduler scheduler;
    private final BackgroundJobServer server;

    public JobRunrRuntime(WorkerProperties properties, JobActivator activator, boolean processJobs) {
        pool = new HikariDataSource(poolConfig(properties));
        StorageProvider initializedStorage = null;
        try {
            var json = new JacksonJsonMapper();
            initializedStorage = new PostgresStorageProvider(pool);
            initializedStorage.setJobMapper(new JobMapper(json));
            storage = initializedStorage;
            scheduler = new JobRequestScheduler(storage);
            server = processJobs ? new BackgroundJobServer(storage, json, activator, serverConfig(properties)) : null;
        } catch (RuntimeException | Error failure) {
            try {
                if (initializedStorage != null) {
                    initializedStorage.close();
                }
            } finally {
                pool.close();
            }
            throw failure;
        }
    }

    /** A short connection timeout keeps a Jobs outage from holding a request thread for Hikari's 30 s default. */
    static HikariConfig poolConfig(WorkerProperties properties) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("tsolve-jobs");
        config.setJdbcUrl(properties.jdbcUrl());
        config.setUsername(properties.username());
        config.setPassword(properties.password());
        config.setMaximumPoolSize(properties.workerCount() + 2);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(properties.connectionTimeout().toMillis());
        return config;
    }

    /**
     * Poll every 5 s to reduce the wait for queued AI suggestions and retries (BUG-632).
     * Twelve intervals preserve JobRunr's default 60 s server timeout.
     */
    static BackgroundJobServerConfiguration serverConfig(WorkerProperties properties) {
        return BackgroundJobServerConfiguration.usingStandardBackgroundJobServerConfiguration()
                .andWorkerCount(properties.workerCount())
                .andPollIntervalInSeconds(5)
                .andServerTimeoutPollIntervalMultiplicand(12);
    }

    public JobRequestScheduler scheduler() {
        return scheduler;
    }

    public javax.sql.DataSource jobsDataSource() {
        return pool;
    }

    @Override
    public boolean isAutoStartup() {
        return server != null;
    }

    @Override
    public void start() {
        if (server != null) {
            server.start();
        }
    }

    @Override
    public void stop() {
        if (isRunning()) {
            server.stop();
        }
    }

    @Override
    public boolean isRunning() {
        return server != null && server.isRunning();
    }

    @Override
    public void close() {
        try {
            stop();
        } finally {
            try {
                storage.close();
            } finally {
                pool.close();
            }
        }
    }
}
