package vn.tsolve.tracker.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Workspace-wide singleton marker for countdown pauses (AC-018.6, OD7): tracks suspension ({@code suspended_at}) and
 * lost Jira access ({@code jira_lost_at}), keeping {@code paused_since} from the first active cause until both clear.
 */
@Entity
@Table(name = "tracker_countdown_pause")
public class CountdownPause {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "tracker_countdown_pause_id")
    private UUID id;

    @Column(name = "singleton", nullable = false, unique = true)
    private boolean singleton = true;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "jira_lost_at")
    private Instant jiraLostAt;

    @Column(name = "paused_since")
    private Instant pausedSince;

    protected CountdownPause() {}

    public CountdownPause(Instant suspendedAt, Instant jiraLostAt, Instant pausedSince) {
        this.suspendedAt = suspendedAt;
        this.jiraLostAt = jiraLostAt;
        this.pausedSince = pausedSince;
    }

    public static CountdownPause unpaused() {
        return new CountdownPause(null, null, null);
    }

    /** Marks the Workspace as Suspended, setting {@code paused_since} if this is the first active pause cause. */
    public boolean markSuspended(Instant at) {
        if (at == null) {
            throw new IllegalArgumentException("Pause time is required");
        }
        if (suspendedAt != null) {
            return false;
        }
        suspendedAt = at;
        if (pausedSince == null) {
            pausedSince = jiraLostAt != null && jiraLostAt.isBefore(at) ? jiraLostAt : at;
        }
        return true;
    }

    /** Marks Jira access as lost, setting {@code paused_since} if this is the first active pause cause. */
    public boolean markJiraLost(Instant at) {
        if (at == null) {
            throw new IllegalArgumentException("Pause time is required");
        }
        if (jiraLostAt != null) {
            return false;
        }
        jiraLostAt = at;
        if (pausedSince == null) {
            pausedSince = suspendedAt != null && suspendedAt.isBefore(at) ? suspendedAt : at;
        }
        return true;
    }

    /** Clears the suspension cause, keeping {@code paused_since} if Jira is still marked lost. */
    public boolean clearSuspended() {
        if (suspendedAt == null) {
            return false;
        }
        suspendedAt = null;
        if (jiraLostAt == null) {
            pausedSince = null;
        }
        return true;
    }

    /** Clears every pause cause and {@code paused_since} when resuming the countdown. */
    public void clearAll() {
        suspendedAt = null;
        jiraLostAt = null;
        pausedSince = null;
    }

    public Instant effectivePausedSince() {
        if (pausedSince != null) {
            return pausedSince;
        }
        if (suspendedAt != null && jiraLostAt != null) {
            return suspendedAt.isBefore(jiraLostAt) ? suspendedAt : jiraLostAt;
        }
        return suspendedAt != null ? suspendedAt : jiraLostAt;
    }

    public boolean isSuspended() {
        return suspendedAt != null;
    }

    public boolean isJiraLost() {
        return jiraLostAt != null;
    }

    public boolean isPaused() {
        return pausedSince != null || suspendedAt != null || jiraLostAt != null;
    }

    public UUID getId() {
        return id;
    }

    public boolean isSingleton() {
        return singleton;
    }

    public Instant getSuspendedAt() {
        return suspendedAt;
    }

    public Instant getJiraLostAt() {
        return jiraLostAt;
    }

    public Instant getPausedSince() {
        return pausedSince;
    }
}
