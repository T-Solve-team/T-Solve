package vn.tsolve.tracker.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class CountdownPauseTest {

    private static final Instant T1 = Instant.parse("2026-12-14T02:00:00Z");
    private static final Instant T2 = Instant.parse("2026-12-14T03:00:00Z");
    private static final Instant T3 = Instant.parse("2026-12-14T04:00:00Z");

    @Test
    void marksSuspendedAndJiraLostSettingPausedSinceFromTheEarliestCause_AC_018_6() {
        CountdownPause fresh = CountdownPause.unpaused();
        assertThat(fresh.isPaused()).isFalse();
        assertThat(fresh.effectivePausedSince()).isNull();
        assertThat(fresh.isSingleton()).isTrue();

        // First cause starts the pause; the same cause twice is a no-op.
        assertThat(fresh.markSuspended(T2)).isTrue();
        assertThat(fresh.markSuspended(T3)).isFalse();
        assertThat(fresh.isSuspended()).isTrue();
        assertThat(fresh.getSuspendedAt()).isEqualTo(T2);
        assertThat(fresh.getPausedSince()).isEqualTo(T2);
        // A later Jira loss keeps the earlier paused_since.
        assertThat(fresh.markJiraLost(T3)).isTrue();
        assertThat(fresh.markJiraLost(T1)).isFalse();
        assertThat(fresh.isJiraLost()).isTrue();
        assertThat(fresh.getJiraLostAt()).isEqualTo(T3);
        assertThat(fresh.getPausedSince()).isEqualTo(T2);

        // Existing causes recorded without paused_since: the earlier one wins, otherwise the new time.
        assertThat(new CountdownPause(null, T1, null).markSuspended(T2)).isTrue();
        CountdownPause lostFirst = new CountdownPause(null, T1, null);
        lostFirst.markSuspended(T2);
        assertThat(lostFirst.getPausedSince()).isEqualTo(T1);
        CountdownPause lostLater = new CountdownPause(null, T3, null);
        lostLater.markSuspended(T2);
        assertThat(lostLater.getPausedSince()).isEqualTo(T2);

        CountdownPause suspendedFirst = new CountdownPause(T1, null, null);
        suspendedFirst.markJiraLost(T2);
        assertThat(suspendedFirst.getPausedSince()).isEqualTo(T1);
        CountdownPause suspendedLater = new CountdownPause(T3, null, null);
        suspendedLater.markJiraLost(T2);
        assertThat(suspendedLater.getPausedSince()).isEqualTo(T2);
        CountdownPause onlyLost = CountdownPause.unpaused();
        onlyLost.markJiraLost(T1);
        assertThat(onlyLost.getPausedSince()).isEqualTo(T1);

        assertThatThrownBy(() -> fresh.markSuspended(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> fresh.markJiraLost(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clearsSuspensionKeepingPausedSinceWhileJiraIsStillLostAndClearsAllOnResume_AC_018_6() {
        assertThat(CountdownPause.unpaused().clearSuspended()).isFalse();

        CountdownPause both = new CountdownPause(T1, T2, T1);
        assertThat(both.clearSuspended()).isTrue();
        assertThat(both.isSuspended()).isFalse();
        assertThat(both.getPausedSince()).isEqualTo(T1);
        assertThat(both.isPaused()).isTrue();

        CountdownPause onlySuspended = new CountdownPause(T1, null, T1);
        assertThat(onlySuspended.clearSuspended()).isTrue();
        assertThat(onlySuspended.getPausedSince()).isNull();
        assertThat(onlySuspended.isPaused()).isFalse();

        both.clearAll();
        assertThat(both.isPaused()).isFalse();
        assertThat(both.getSuspendedAt()).isNull();
        assertThat(both.getJiraLostAt()).isNull();
        assertThat(both.getPausedSince()).isNull();
    }

    @Test
    void effectivePausedSinceFallsBackToTheEarliestRecordedCause_AC_018_6() {
        assertThat(new CountdownPause(T1, T2, T3).effectivePausedSince()).isEqualTo(T3);
        assertThat(new CountdownPause(T1, T2, null).effectivePausedSince()).isEqualTo(T1);
        assertThat(new CountdownPause(T2, T1, null).effectivePausedSince()).isEqualTo(T1);
        assertThat(new CountdownPause(T1, null, null).effectivePausedSince()).isEqualTo(T1);
        assertThat(new CountdownPause(null, T2, null).effectivePausedSince()).isEqualTo(T2);
        assertThat(new CountdownPause(T1, null, null).isPaused()).isTrue();
        assertThat(new CountdownPause(null, T2, null).isPaused()).isTrue();
        assertThat(new CountdownPause(null, null, T3).isPaused()).isTrue();
    }
}
