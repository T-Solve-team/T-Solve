package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import vn.tsolve.analytics.service.port.TrackerIssueHistory.Issue;
import vn.tsolve.tracker.dto.TrackerIssueRecord;
import vn.tsolve.tracker.exception.TrackerUnavailableException;
import vn.tsolve.tracker.service.TrackerIssueHistory;

class DashboardIssueHistoryAdapterTest {

    private static final Instant SINCE = Instant.parse("2026-12-20T10:15:30Z");

    private final TrackerIssueHistory history = mock(TrackerIssueHistory.class);
    private final DashboardIssueHistoryAdapter adapter = new DashboardIssueHistoryAdapter(history);

    @Test
    void passesEveryFieldOfTheTrackersIssueToTheDashboard_AC_022_1_AC_007_2() {
        Instant resolved = SINCE.plusSeconds(60);
        Instant changed = SINCE.plusSeconds(61);
        given(history.issues("SUP", SINCE))
                .willReturn(List.of(new TrackerIssueRecord("SUP-1", SINCE, resolved, "done", changed, "acc-an")));

        assertThat(adapter.issues("SUP", SINCE))
                .containsExactly(new Issue("SUP-1", SINCE, resolved, "done", changed, "acc-an"));
    }

    @Test
    void letsATrackerFailureReachTheJob_AC_022_3_AC_007_8() {
        var failure = new TrackerUnavailableException();
        given(history.issues("SUP", SINCE)).willThrow(failure);

        assertThatThrownBy(() -> adapter.issues("SUP", SINCE)).isSameAs(failure);
    }
}
