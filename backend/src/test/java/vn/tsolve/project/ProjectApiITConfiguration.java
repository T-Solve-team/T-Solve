package vn.tsolve.project;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.tracker.dto.ChatbotProjectCheck;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerRole;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.service.TrackerProjectService;

/** Shares one context for all Project ITs; the Jira double asserts no active transaction (D61, backend AGENTS.md section 4). */
@TestConfiguration(proxyBeanMethods = false)
@Import(TwoTenantDatabases.class)
public class ProjectApiITConfiguration {
    @Bean
    @Primary
    FakeTrackerProjectService fakeTrackerProjectService() {
        return new FakeTrackerProjectService();
    }

    @Bean
    @Primary
    FakeJiraSyncRequests fakeJiraSyncRequests() {
        return new FakeJiraSyncRequests();
    }

    /**
     * Waits until some session of {@code db} is blocked by {@code holder}'s locks, so a waiter IT commits the holder
     * only once the Save really waits. Polls the condition for at most 10 s; never a blind sleep.
     */
    public static void awaitBlockedBy(JdbcTemplate db, Connection holder) throws SQLException, InterruptedException {
        int holderPid;
        try (var statement = holder.createStatement();
                var rs = statement.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            holderPid = rs.getInt(1);
        }
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (System.nanoTime() < deadline) {
            Integer waiting = db.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid))",
                    Integer.class,
                    holderPid);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("No session waited on the holder's lock within 10 s");
    }

    public static class FakeTrackerProjectService implements TrackerProjectService {
        private static final Runnable NOTHING = () -> {};

        private final Map<String, TrackerProjectLookup> stubs = new ConcurrentHashMap<>();
        private final Map<String, TrackerIssueTypes> issueTypes = new ConcurrentHashMap<>();
        private final List<String> requested = new CopyOnWriteArrayList<>();
        private volatile Runnable hook = NOTHING;

        public void stub(String key, TrackerProjectLookup lookup) {
            stubs.put(key, lookup);
        }

        public void stubIssueTypes(String key, TrackerIssueTypes types) {
            issueTypes.put(key, types);
        }

        /** Runs during the Jira read, outside any transaction: a race barrier or a concurrent change. */
        public void beforeAnswer(Runnable hook) {
            this.hook = hook;
        }

        public void reset() {
            stubs.clear();
            issueTypes.clear();
            requested.clear();
            hook = NOTHING;
        }

        public List<String> calls() {
            return List.copyOf(requested);
        }

        @Override
        public TrackerProjectLookup findProject(String key) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("Jira called inside a transaction");
            }
            requested.add(key);
            hook.run();
            return stubs.getOrDefault(key, TrackerProjectLookup.failed(Outcome.NOT_FOUND));
        }

        @Override
        public TrackerIssueTypes issueTypes(String key) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("Jira called inside a transaction");
            }
            requested.add(key);
            return issueTypes.getOrDefault(key, TrackerIssueTypes.failed(Outcome.NOT_FOUND));
        }

        @Override
        public TrackerProjectList listProjects() {
            throw new AssertionError("Project ITs never list Jira projects");
        }

        @Override
        public ChatbotProjectCheck checkChatbotProject(String projectKey) {
            throw new AssertionError("Project ITs never check a Chatbot project");
        }

        @Override
        public Optional<List<TrackerRole>> projectRoles(String projectKey) {
            throw new AssertionError("Project ITs never read Jira roles");
        }

        @Override
        public Optional<TrackerRoleActors> roleActors(String projectKey, long roleId) {
            throw new AssertionError("Project ITs never read Jira roles");
        }
    }

    /** Records Jira sync requests and asserts they run outside any transaction (after commit, AC-014.4). */
    public static class FakeJiraSyncRequests implements JiraSyncRequests {
        private final AtomicInteger calls = new AtomicInteger();
        private final AtomicReference<RuntimeException> nextFailure = new AtomicReference<>();

        public void reset() {
            calls.set(0);
            nextFailure.set(null);
        }

        public void failWith(RuntimeException failure) {
            nextFailure.set(failure);
        }

        public int callCount() {
            return calls.get();
        }

        @Override
        public void requestRun() {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("JiraSyncRequests.requestRun() called inside a transaction");
            }
            calls.incrementAndGet();
            RuntimeException failure = nextFailure.get();
            if (failure != null) {
                throw failure;
            }
        }
    }
}
