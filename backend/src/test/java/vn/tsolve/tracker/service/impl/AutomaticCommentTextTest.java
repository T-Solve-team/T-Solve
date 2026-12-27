package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import vn.tsolve.tracker.dto.CommentRun;

class AutomaticCommentTextTest {

    private static final String SOLVED_URL = "https://acme.tsolve.io.vn/answer/" + "s".repeat(43);
    private static final String NOT_SOLVED_URL = "https://acme.tsolve.io.vn/answer/" + "n".repeat(43);

    @Test
    void writesTheSuggestionTheQuestionAndTheTwoAnswerLinksAndKeepsThemWhenCut_AC_016_1_AC_012_5_EDGE_57() {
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

        // The links survive when the suggestion is cut at Jira's limit (EDGE-57).
        paragraphs = AutomaticCommentText.paragraphs("x".repeat(40_000), SOLVED_URL, NOT_SOLVED_URL);

        int visible = paragraphs.stream()
                .flatMap(List::stream)
                .mapToInt(run -> run.text().length())
                .sum();
        assertThat(visible).isLessThanOrEqualTo(Msg80.MAX_LENGTH);
        assertThat(paragraphs.get(paragraphs.size() - 1))
                .extracting(CommentRun::href)
                .containsExactly(SOLVED_URL, null, NOT_SOLVED_URL);
    }

    @Test
    void writesPlainTextWithoutMarkdownOrSourceLabels_AC_012_1_AC_012_2_BUG_638() {
        String suggestion = """
            **Giải pháp 2**
            - **Triệu chứng:** VPN bị ngắt
            ### Các bước
            * **Bước 1:** Mở client (Giải pháp 2)
            Theo Giải pháp 2, khởi động lại máy.
            Solution 1: Restart the client.
            **Giải pháp 1 - Khởi động lại VPN**
            2. GIẢI PHÁP 3— Kết nối lại [theo giải pháp 3].
            * `ping vpn` (see solution 1)
            Try Solution 2 again [from Solution 2].
            """;

        List<List<CommentRun>> paragraphs = AutomaticCommentText.paragraphs(suggestion, SOLVED_URL, NOT_SOLVED_URL);

        assertThat(paragraphs.subList(1, paragraphs.size() - 2))
                .containsExactly(
                        List.of(CommentRun.text("- Triệu chứng: VPN bị ngắt")),
                        List.of(CommentRun.text("Các bước")),
                        List.of(CommentRun.text("- Bước 1: Mở client")),
                        List.of(CommentRun.text("Theo Giải pháp này, khởi động lại máy.")),
                        List.of(CommentRun.text("Restart the client.")),
                        List.of(CommentRun.text("Khởi động lại VPN")),
                        List.of(CommentRun.text("2. Kết nối lại.")),
                        List.of(CommentRun.text("- `ping vpn`")),
                        List.of(CommentRun.text("Try this solution again.")));
    }

    @Test
    void namesNoSourceNumberInASentence_AC_016_1_BUG_670() {
        String suggestion = """
            Hãy thử cách giải quyết thứ hai: khởi động lại Outlook.
            Với lỗi này, tôi đề xuất giải pháp số 1.
            Giải pháp số 2: Tắt add-in.
            Giải pháp thứ 3 cần quyền quản trị.
            Try the second solution, then solution #1.
            Cách thứ hai: gỡ add-in.
            Chạy `echo giải pháp số 1`.
            Dùng giải pháp số hóa hồ sơ.
            """;

        List<List<CommentRun>> paragraphs = AutomaticCommentText.paragraphs(suggestion, SOLVED_URL, NOT_SOLVED_URL);

        assertThat(paragraphs.subList(1, paragraphs.size() - 2))
                .extracting(paragraph -> paragraph.getFirst().text())
                .containsExactly(
                        "Hãy thử cách giải quyết này: khởi động lại Outlook.",
                        "Với lỗi này, tôi đề xuất giải pháp này.",
                        "Tắt add-in.",
                        "Giải pháp này cần quyền quản trị.",
                        "Try this solution, then this solution.",
                        "Cách thứ hai: gỡ add-in.",
                        "Chạy `echo giải pháp số 1`.",
                        "Dùng giải pháp số hóa hồ sơ.");
    }

    @Test
    void keepsTheSignsOfACommand_BUG_638() {
        List<String> lines = List.of(
                "src/**/target/**",
                "**/*.log",
                "**/node_modules/**",
                "* * * * * /opt/run.sh",
                "* 2 * * * /opt/run.sh",
                "# systemctl restart nginx",
                "`rm **/*.log`",
                "`echo **x**`",
                "`echo (Solution 2)`",
                "python __init__.py",
                "2**3**4",
                "Resolution 2",
                "Upgrade to Solution 2.1",
                "Dùng giải pháp 2 lớp");
        String suggestion = String.join("\n", lines) + "\n```sh\necho **x**\n```";

        List<List<CommentRun>> paragraphs = AutomaticCommentText.paragraphs(suggestion, SOLVED_URL, NOT_SOLVED_URL);

        assertThat(paragraphs.subList(1, paragraphs.size() - 3))
                .extracting(paragraph -> paragraph.getFirst().text())
                .containsExactlyElementsOf(lines);
        assertThat(paragraphs.get(paragraphs.size() - 3)).containsExactly(CommentRun.text("echo **x**"));
    }
}
