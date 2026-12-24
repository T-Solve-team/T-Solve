package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.ticket.dto.OpenDraft;

class DraftReminderMessageTest {

    private static final UUID WRITER = new UUID(336, 1);
    // 2026-11-13 23:30 UTC is already 2026-11-14 in Asia/Ho_Chi_Minh.
    private static final OpenDraft NEWER = new OpenDraft(WRITER, "SAM1-16", Instant.parse("2026-11-13T23:30:00Z"));
    private static final OpenDraft OLDER = new OpenDraft(WRITER, "SAM1-9", Instant.parse("2026-11-10T02:00:00Z"));

    @Test
    void listsEveryOpenDraftNewestFirstWithItsVietnamDateAndIssueLinks_AC_011_3() {
        DraftReminderMessage message =
                DraftReminderMessage.of(List.of(NEWER, OLDER), "https://acme.atlassian.net/", "Ngo Bao");

        assertThat(message.subject()).isEqualTo("You have 2 unsubmitted Solution drafts in T-Solve");
        assertThat(message.body()).isEqualTo("""
                        - SAM1-16, last saved 2026-11-14: https://acme.atlassian.net/browse/SAM1-16
                        - SAM1-9, last saved 2026-11-10: https://acme.atlassian.net/browse/SAM1-9

                        Open the issue and use Continue draft in the T-Solve panel to submit it.
                        """);
        String html = message.html();
        assertThat(html)
                .startsWith("<!doctype html>")
                .contains(
                        "Draft reminder",
                        "<h1",
                        "You have 2 unsubmitted Solution drafts in T-Solve",
                        "Hi Ngo Bao,",
                        "href=\"https://acme.atlassian.net/browse/SAM1-16\"",
                        "2026-11-14",
                        "Open the issue and use Continue draft in the T-Solve panel to submit it.",
                        "You got this email because you have unsubmitted Solution drafts on T-Solve.",
                        "This is an automated message")
                .doesNotContain("{{", "Jira");
        // Newest saved first, as in the plain-text body.
        assertThat(html.indexOf("SAM1-16")).isLessThan(html.indexOf("SAM1-9"));
        assertThat(html.split(">Open issue</a>", -1)).hasSize(3);
        assertThat(html.split("href=\"https://acme.atlassian.net/browse/SAM1-16\"", -1))
                .as("the key and the button both open the issue")
                .hasSize(3);
        assertThat(html.split("href=\"https://acme.atlassian.net/browse/SAM1-9\"", -1))
                .hasSize(3);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "https://", "http://acme.atlassian.net"})
    void leavesOutTheLinkAndButtonWithoutAUsableSiteUrl_AC_011_3(String siteUrl) {
        DraftReminderMessage message = DraftReminderMessage.of(List.of(OLDER), siteUrl, "Ngo Bao");

        assertThat(message.body())
                .startsWith("- SAM1-9, last saved 2026-11-10\n")
                .doesNotContain("http");
        assertThat(message.html())
                .contains(">SAM1-9</td>")
                .doesNotContain("href=")
                .doesNotContain("Open issue");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void greetsWithoutANameWhenTheFullNameIsBlankAndCountsOneDraft_AC_011_3(String fullName) {
        DraftReminderMessage message = DraftReminderMessage.of(List.of(NEWER), "", fullName);

        assertThat(message.subject()).isEqualTo("You have 1 unsubmitted Solution draft in T-Solve");
        assertThat(message.html()).contains("Hi there,");
    }

    @Test
    void escapesTheNameAndTheIssueKeyAndKeepsTemplateSyntaxLiteral_AC_011_3() {
        OpenDraft odd = new OpenDraft(WRITER, "SAM1-1\"><x", Instant.parse("2026-11-10T02:00:00Z"));

        DraftReminderMessage message =
                DraftReminderMessage.of(List.of(odd), "https://acme.atlassian.net", "<b>Bao</b> {{rows}}");

        assertThat(message.html())
                .contains("Hi &lt;b&gt;Bao&lt;/b&gt; {{rows}},", "SAM1-1%22%3E%3Cx")
                .doesNotContain("<b>Bao</b>", "\"><x");
    }
}
