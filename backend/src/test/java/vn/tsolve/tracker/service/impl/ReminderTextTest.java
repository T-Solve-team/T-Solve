package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class ReminderTextTest {

    @Test
    void formatsReminderWithCloseTimeInWorkspaceTimeZoneAndPrefix_AC_018_1() {
        // Wednesday 2026-12-16 15:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-16T08:00:00Z.
        Instant closeAt = Instant.parse("2026-12-16T08:00:00Z");
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");

        String formatted = ReminderText.format(closeAt, zone);

        assertThat(formatted)
                .startsWith(ReminderText.PREFIX)
                .isEqualTo("T-Solve reminder: we have not heard back about the suggestion above. If there is no"
                        + " answer, this issue will be closed on Wed 16 Dec 2026, 15:00 (Asia/Ho_Chi_Minh)."
                        + " Please answer with one of the links in the T-Solve comment above, or add a comment"
                        + " here.");
        assertThat(ReminderText.paragraphs(closeAt, zone)).containsExactly(formatted);
    }

    @Test
    void formatsSingleDigitDayAndNonDefaultWorkspaceTimeZone_AC_018_1() {
        // Wednesday 2026-12-09 09:05 America/New_York (-05:00) = 2026-12-09T14:05:00Z.
        Instant closeAt = Instant.parse("2026-12-09T14:05:00Z");
        ZoneId zone = ZoneId.of("America/New_York");

        String formatted = ReminderText.format(closeAt, zone);

        assertThat(formatted)
                .isEqualTo("T-Solve reminder: we have not heard back about the suggestion above. If there is no"
                        + " answer, this issue will be closed on Wed 9 Dec 2026, 09:05 (America/New_York)."
                        + " Please answer with one of the links in the T-Solve comment above, or add a comment"
                        + " here.");
    }

    @Test
    void rejectsNullCloseTimeOrTimeZone_AC_018_1() {
        Instant closeAt = Instant.parse("2026-12-16T08:00:00Z");
        ZoneId zone = ZoneId.of("UTC");

        assertThatThrownBy(() -> ReminderText.format(null, zone)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReminderText.format(closeAt, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
