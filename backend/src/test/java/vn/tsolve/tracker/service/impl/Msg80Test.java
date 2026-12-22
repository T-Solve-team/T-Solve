package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class Msg80Test {

    @Test
    void wrapsTheSuggestionInMsg80WithNoSourceAndNoPanelQuestion_AC_012_1_AC_012_2() {
        assertThat(Msg80.paragraphs("Update the VPN client to 5.2.", 0))
                .containsExactly("T-Solve suggestion:", "Update the VPN client to 5.2.");
    }

    @Test
    void keepsEachLineOfTheSuggestionAsItsOwnParagraph_EDGE_57() {
        assertThat(Msg80.paragraphs("1. Update the client.\n\n2. Turn off Wi-Fi power saving.  \r\n", 0))
                .containsExactly("T-Solve suggestion:", "1. Update the client.", "2. Turn off Wi-Fi power saving.");
    }

    @Test
    void cutsASuggestionLongerThanJiraAcceptsWithAnEllipsisLeavingTheReservedRoom_EDGE_57() {
        List<String> paragraphs = Msg80.paragraphs("x".repeat(40_000), 200);

        int total = paragraphs.stream().mapToInt(String::length).sum();
        assertThat(total).isLessThanOrEqualTo(Msg80.MAX_LENGTH - 200);
        assertThat(paragraphs.get(1)).endsWith("…");
        // No room left for even the ellipsis: the prefix alone is kept.
        assertThat(Msg80.paragraphs("x".repeat(40_000), Msg80.MAX_LENGTH - Msg80.PREFIX.length() - 1))
                .containsExactly(Msg80.PREFIX);
    }
}
