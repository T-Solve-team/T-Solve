package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import vn.tsolve.tracker.dto.CommentRun;

class AutomaticCommentTextTest {

    private static final String SOLVED_URL = "https://acme.tsolve.io.vn/answer/" + "s".repeat(43);
    private static final String NOT_SOLVED_URL = "https://acme.tsolve.io.vn/answer/" + "n".repeat(43);

    @Test
    void writesTheSuggestionTheQuestionAndTheTwoAnswerLinks_AC_016_1_AC_012_5() {
        List<List<CommentRun>> paragraphs =
                AutomaticCommentText.paragraphs("Restart the VPN service.", SOLVED_URL, NOT_SOLVED_URL);

        assertThat(paragraphs)
                .containsExactly(
                        List.of(CommentRun.text("T-Solve suggestion:")),
                        List.of(CommentRun.text("Restart the VPN service.")),
                        List.of(CommentRun.text(
                                "This is an automatic reply from T-Solve. Did this solve your problem?")),
                        List.of(
                                CommentRun.link("Solved", SOLVED_URL),
                                CommentRun.text(" · "),
                                CommentRun.link("Not solved", NOT_SOLVED_URL)));
        // The runs never print a link's address, so a logged comment shows no token (edge row 113).
        assertThat(paragraphs.get(3))
                .extracting(CommentRun::toString)
                .containsExactly("CommentRun[link]", "CommentRun[text]", "CommentRun[link]");
    }

    @Test
    void keepsTheLinksWhenTheSuggestionIsCutAtJirasLimit_EDGE_57() {
        List<List<CommentRun>> paragraphs =
                AutomaticCommentText.paragraphs("x".repeat(40_000), SOLVED_URL, NOT_SOLVED_URL);

        int visible = paragraphs.stream()
                .flatMap(List::stream)
                .mapToInt(run -> run.text().length())
                .sum();
        assertThat(visible).isLessThanOrEqualTo(Msg80.MAX_LENGTH);
        assertThat(paragraphs.get(paragraphs.size() - 1))
                .extracting(CommentRun::href)
                .containsExactly(SOLVED_URL, null, NOT_SOLVED_URL);
    }
}
