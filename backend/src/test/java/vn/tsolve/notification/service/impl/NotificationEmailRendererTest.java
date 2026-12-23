package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.notification.dto.NotificationEmailContent;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.worker.dto.OutboundEmail;

class NotificationEmailRendererTest {

    private static final String ORIGIN = "https://acme.tsolve.test";
    private static final String JIRA = "https://jira.example.test";
    private static final Instant CREATED = Instant.parse("2026-11-14T18:42:00Z");
    private static final String TICKET = UUID.randomUUID().toString();
    private static final Pattern BUTTON = Pattern.compile("<a href=\"([^\"]*)\"[^>]*>([^<]*)</a>");
    private static final List<String> ALL_BUTTON_LABELS = List.of("Update in Jira", "Open in T-Solve", "Open in Jira");

    private final NotificationEmailRenderer renderer = new NotificationEmailRenderer();

    private static NotificationTarget issue() {
        return new NotificationTarget(NotificationTargetType.ISSUE, "OPS-251", "Deploy fails", "OPS-251", null, "Ops");
    }

    /** Distinct source ticket key and Jira issue key, as the review fixtures require. */
    private static NotificationTarget solution(String key, String jiraIssueKey) {
        return new NotificationTarget(NotificationTargetType.SOLUTION, TICKET, "Fix login", key, jiraIssueKey, "Ops");
    }

    private static NotificationEmailContent content(
            NotificationType type, NotificationTarget target, String text, String origin, String jiraSite) {
        return new NotificationEmailContent(
                type, target, text, "linh@example.test", "Linh", CREATED, "Acme Corp", origin, jiraSite);
    }

    private OutboundEmail render(
            NotificationType type, NotificationTarget target, String text, String origin, String jiraSite) {
        return renderer.render(content(type, target, text, origin, jiraSite));
    }

    private static List<String> buttons(String html) {
        var found = new ArrayList<String>();
        var matcher = BUTTON.matcher(html);
        while (matcher.find()) {
            found.add(matcher.group(2) + " -> " + matcher.group(1));
        }
        return found;
    }

    @Test
    void AC_005_2_keepsLegacySubjectPhrasesWithSourceKeyOrTargetTitleAndBodyParity() {
        // Sentences of the catalogue, one per emailed type; the two review types keep their legacy phrases.
        Map<NotificationType, String> subjects = Map.of(
                NotificationType.SOLUTION_REJECTED, "[SRC-12] Your ticket was rejected",
                NotificationType.SOLUTION_CHANGES_REQUESTED, "[SRC-12] Changes requested for your ticket",
                NotificationType.REVIEW_DEADLINE_NEAR, "[SRC-12] Review deadline is near",
                NotificationType.SOLUTION_NEEDS_UPDATE, "[SRC-12] Solution needs update",
                NotificationType.SOLUTION_UPDATE_ASSIGNED, "[SRC-12] Solution update assigned to you");
        subjects.forEach((type, subject) -> assertThat(render(type, solution("SRC-12", "JIRA-77"), null, ORIGIN, JIRA)
                        .subject())
                .isEqualTo(subject));
        assertThat(render(NotificationType.ISSUE_HANDED_OVER, issue(), null, ORIGIN, JIRA)
                        .subject())
                .isEqualTo("[OPS-251] Issue handed to you");
        assertThat(render(NotificationType.ISSUE_ACTION_FAILED, issue(), null, ORIGIN, JIRA)
                        .subject())
                .isEqualTo("[OPS-251] Action failed in Jira");
        // A missing (or blank) source ticket key puts the target title in the brackets, review emails included.
        assertThat(render(NotificationType.SOLUTION_REJECTED, solution(null, "JIRA-77"), "r", ORIGIN, JIRA)
                        .subject())
                .isEqualTo("[Fix login] Your ticket was rejected");
        assertThat(render(NotificationType.SOLUTION_CHANGES_REQUESTED, solution(" ", null), "r", ORIGIN, JIRA)
                        .subject())
                .isEqualTo("[Fix login] Changes requested for your ticket");
        assertThat(render(NotificationType.SOLUTION_NEEDS_UPDATE, solution(null, null), null, ORIGIN, JIRA)
                        .subject())
                .isEqualTo("[Fix login] Solution needs update");

        // The facts the retired review email carried, in both parts.
        for (var type : List.of(NotificationType.SOLUTION_REJECTED, NotificationType.SOLUTION_CHANGES_REQUESTED)) {
            boolean reject = type == NotificationType.SOLUTION_REJECTED;
            var email = render(type, solution("SRC-12", "JIRA-77"), "Add the log", ORIGIN, JIRA);
            var facts = new ArrayList<>(List.of(
                    reject ? "Rejected" : "Changes requested",
                    reject ? "Your ticket was rejected" : "Your ticket needs a few changes",
                    reject ? "Rejection reason" : "Review comment",
                    "SRC-12 · Ops",
                    "Fix login",
                    "Add the log",
                    "15 Nov 2026, 01:42 (GMT+7)",
                    "automated message"));
            facts.add(
                    reject
                            ? "Hi Linh, a reviewer has rejected your ticket. The reason is below."
                            : "Hi Linh, a reviewer asked for changes before your ticket can be approved.");
            for (String fact : facts) {
                assertThat(email.bodyHtml()).contains(fact);
                assertThat(email.bodyText()).contains(fact);
            }
        }
    }

    @Test
    void AC_005_3_rendersSharedLayoutWithOptionalValues() {
        var full = render(NotificationType.ISSUE_HANDED_OVER, issue(), "Please take a look.", ORIGIN, JIRA);
        assertThat(full.recipient()).isEqualTo("linh@example.test");
        assertThat(full.bodyHtml())
                .contains("T-Solve", "Issue handed to you", "Hi Linh,", "OPS-251 · Ops", "Deploy fails")
                .contains("15 Nov 2026, 01:42 (GMT+7)", "Reason", "Please take a look.", "Acme Corp")
                .contains("automated message")
                .doesNotContain("{{", "}}", "<img", "<script", "<link", "src=");
        assertThat(full.bodyText())
                .contains("T-Solve", "Issue handed to you", "Hi Linh,", "OPS-251 · Ops", "Deploy fails")
                .contains("15 Nov 2026, 01:42 (GMT+7)", "Reason", "Please take a look.", "Acme Corp")
                .contains("automated message")
                .doesNotContain("{{", "}}", "<");

        // No stored name, project, text or Workspace name: the optional pieces disappear, nothing dangles.
        var bare = renderer.render(new NotificationEmailContent(
                NotificationType.ISSUE_ACTION_FAILED,
                new NotificationTarget(NotificationTargetType.ISSUE, "OPS-251", "Deploy fails", "OPS-251", null, null),
                null,
                "linh@example.test",
                "  ",
                CREATED,
                null,
                null,
                null));
        for (String part : List.of(bare.bodyHtml(), bare.bodyText())) {
            assertThat(part)
                    .contains("Hi there,", "OPS-251", "Deploy fails", "Action failed in Jira")
                    .doesNotContain("Reason", "{{", "}}", "null", "OPS-251 ·", "workspace", "Open in");
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void AC_005_3_BUG_213_omitsProjectSeparatorWhenProjectNameIsBlank(String project) {
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TICKET, "Login fails", "ITS-1", "ITS-1", project);

        var email = render(NotificationType.SOLUTION_REJECTED, target, "Evidence", ORIGIN, JIRA);

        assertThat(email.bodyHtml()).contains(">ITS-1</div>").doesNotContain("ITS-1 ·");
        assertThat(email.bodyText()).contains("\nITS-1\nLogin fails\n").doesNotContain("ITS-1 ·");
    }

    @ParameterizedTest
    @EnumSource(
            value = NotificationType.class,
            names = {"SOLUTION_REJECTED", "SOLUTION_CHANGES_REQUESTED"})
    void AC_005_3_AC_005_10_rendersBothReviewEmailButtonsUsingJiraIssueKeyInSharedLayout(NotificationType type) {
        var email = render(type, solution("SRC-12", "JIRA-77"), "Add the log", ORIGIN, JIRA);

        // The Jira button uses the Solution's jiraIssueKey, never the source ticket key.
        assertThat(buttons(email.bodyHtml()))
                .containsExactly(
                        "Update in Jira -> " + JIRA + "/browse/JIRA-77",
                        "Open in T-Solve -> " + ORIGIN + "/tickets/" + TICKET);
        assertThat(email.bodyHtml())
                .contains("Hi Linh,", "SRC-12 · Ops", "Fix login", "Acme Corp")
                .doesNotContain("<img", "SRC-12/", "/browse/SRC-12");
        assertThat(email.bodyText())
                .contains(
                        type == NotificationType.SOLUTION_REJECTED ? "Rejection reason" : "Review comment",
                        "Add the log")
                .containsSubsequence(
                        "Update in Jira: " + JIRA + "/browse/JIRA-77",
                        "Open in T-Solve: " + ORIGIN + "/tickets/" + TICKET)
                .doesNotContain("/browse/SRC-12");
    }

    @Test
    void AC_005_4_escapesValuesAndPreservesLineBreaks() {
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TICKET, "<b>Fix</b> & \"go\"\nnow", "SRC<1>", "JIRA-77", "Ops&Co");
        var email = renderer.render(new NotificationEmailContent(
                NotificationType.SOLUTION_REJECTED,
                target,
                "line one\r\nline <script>alert(1)</script>\nline {{buttons}}",
                "linh@example.test",
                "Linh <Admin>",
                CREATED,
                "Acme & <Sons>",
                ORIGIN,
                JIRA));

        assertThat(email.bodyHtml())
                .contains("&lt;b&gt;Fix&lt;/b&gt; &amp; &quot;go&quot;", "SRC&lt;1&gt;", "Ops&amp;Co")
                .contains("Linh &lt;Admin&gt;", "Acme &amp; &lt;Sons&gt;")
                .contains("line one<br>line &lt;script&gt;alert(1)&lt;/script&gt;<br>line {{buttons}}")
                .doesNotContain("<script>", "<b>Fix</b>");
        assertThat(email.subject())
                .isEqualTo("[SRC<1>] Your ticket was rejected")
                .doesNotContain("\n", "\r");
        assertThat(render(NotificationType.SOLUTION_REJECTED, target, null, ORIGIN, JIRA)
                        .subject())
                .doesNotContain("\n", "\r");
        var noKey =
                new NotificationTarget(NotificationTargetType.SOLUTION, TICKET, "Fix\r\nnow\nplease", null, null, null);
        assertThat(render(NotificationType.SOLUTION_REJECTED, noKey, null, ORIGIN, null)
                        .subject())
                .isEqualTo("[Fix  now please] Your ticket was rejected");
        assertThat(email.bodyText()).contains("line one", "line <script>alert(1)</script>");
    }

    @ParameterizedTest
    @MethodSource("linkCases")
    void AC_005_5_AC_005_9_AC_005_10_buildsOnlyValidButtonsForEachTargetAndOrigin(
            NotificationType type,
            NotificationTarget target,
            String text,
            String origin,
            String jiraSite,
            List<String> expectedButtons,
            String expectedSubject) {
        var email = render(type, target, text, origin, jiraSite);

        assertThat(email.subject()).isEqualTo(expectedSubject);
        assertThat(buttons(email.bodyHtml())).containsExactlyElementsOf(expectedButtons);
        int cursor = -1;
        for (String expected : expectedButtons) {
            String plainLine = expected.replace(" -> ", ": ");
            int next = email.bodyText().indexOf(plainLine, cursor + 1);
            assertThat(next).as(plainLine).isGreaterThan(cursor);
            cursor = next;
        }
        List<String> presentLabels = expectedButtons.stream()
                .map(entry -> entry.substring(0, entry.indexOf(" -> ")))
                .toList();
        for (String label : ALL_BUTTON_LABELS) {
            boolean expectedPresent = presentLabels.contains(label);
            assertThat(email.bodyHtml().contains(label)).as("html " + label).isEqualTo(expectedPresent);
            assertThat(email.bodyText().contains(label)).as("text " + label).isEqualTo(expectedPresent);
        }
        boolean expectsBrowse = expectedButtons.stream().anyMatch(entry -> entry.contains("/browse/"));
        assertThat(email.bodyHtml().contains("/browse/")).isEqualTo(expectsBrowse);
        assertThat(email.bodyText().contains("/browse/")).isEqualTo(expectsBrowse);
    }

    private static Stream<Arguments> linkCases() {
        var issueTsolve = "Open in T-Solve -> " + ORIGIN + "/issue-assist/OPS-251";
        var issueJira = "Open in Jira -> " + JIRA + "/browse/OPS-251";
        var solutionTsolve = "Open in T-Solve -> " + ORIGIN + "/tickets/" + TICKET;
        var solutionJira = "Update in Jira -> " + JIRA + "/browse/JIRA-77";
        var blankKeyIssue = new NotificationTarget(NotificationTargetType.ISSUE, " ", "Deploy fails", null, null, null);
        var gapTarget = new NotificationTarget(
                NotificationTargetType.KNOWLEDGE_GAP, TICKET, "Gap title", "IGNORED-KEY", null, null);
        return Stream.of(
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        ORIGIN,
                        null,
                        List.of(issueTsolve),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        null,
                        JIRA,
                        List.of(issueJira),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        "",
                        JIRA,
                        List.of(issueJira),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        "  ",
                        JIRA,
                        List.of(issueJira),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        null,
                        null,
                        List.of(),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_ACTION_FAILED,
                        issue(),
                        "Transition refused",
                        ORIGIN,
                        JIRA + "//",
                        List.of(issueTsolve, issueJira),
                        "[OPS-251] Action failed in Jira"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        ORIGIN,
                        "",
                        List.of(issueTsolve),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        ORIGIN,
                        "http://jira.example.test",
                        List.of(issueTsolve),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        ORIGIN,
                        "ftp://jira.example.test",
                        List.of(issueTsolve),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        issue(),
                        null,
                        ORIGIN,
                        "https://",
                        List.of(issueTsolve),
                        "[OPS-251] Issue handed to you"),
                Arguments.of(
                        NotificationType.ISSUE_HANDED_OVER,
                        blankKeyIssue,
                        null,
                        ORIGIN,
                        JIRA,
                        List.of(),
                        "[Deploy fails] Issue handed to you"),
                Arguments.of(
                        NotificationType.SOLUTION_REJECTED,
                        solution("SRC-12", "JIRA-77"),
                        "Why",
                        ORIGIN,
                        null,
                        List.of(solutionTsolve),
                        "[SRC-12] Your ticket was rejected"),
                Arguments.of(
                        NotificationType.SOLUTION_REJECTED,
                        solution("SRC-12", "JIRA-77"),
                        "Why",
                        ORIGIN,
                        "http://jira.example.test",
                        List.of(solutionTsolve),
                        "[SRC-12] Your ticket was rejected"),
                Arguments.of(
                        NotificationType.SOLUTION_CHANGES_REQUESTED,
                        solution("SRC-12", "JIRA-77"),
                        "Why",
                        ORIGIN,
                        "",
                        List.of(solutionTsolve),
                        "[SRC-12] Changes requested for your ticket"),
                Arguments.of(
                        NotificationType.SOLUTION_REJECTED,
                        solution("SRC-12", null),
                        "Why",
                        ORIGIN,
                        JIRA,
                        List.of(solutionTsolve),
                        "[SRC-12] Your ticket was rejected"),
                Arguments.of(
                        NotificationType.SOLUTION_CHANGES_REQUESTED,
                        solution("SRC-12", "  "),
                        "Why",
                        ORIGIN,
                        JIRA,
                        List.of(solutionTsolve),
                        "[SRC-12] Changes requested for your ticket"),
                Arguments.of(
                        NotificationType.SOLUTION_REJECTED,
                        solution("SRC-12", "JIRA-77"),
                        "Why",
                        null,
                        JIRA,
                        List.of(solutionJira),
                        "[SRC-12] Your ticket was rejected"),
                Arguments.of(
                        NotificationType.SOLUTION_CHANGES_REQUESTED,
                        solution("SRC-12", "JIRA-77"),
                        "Why",
                        null,
                        JIRA,
                        List.of(solutionJira),
                        "[SRC-12] Changes requested for your ticket"),
                Arguments.of(
                        NotificationType.REVIEW_DEADLINE_NEAR,
                        solution("SRC-12", "JIRA-77"),
                        null,
                        ORIGIN,
                        JIRA,
                        List.of(solutionTsolve),
                        "[SRC-12] Review deadline is near"),
                Arguments.of(
                        NotificationType.KNOWLEDGE_GAP_ASSIGNED,
                        gapTarget,
                        null,
                        ORIGIN,
                        JIRA,
                        List.of("Open in T-Solve -> " + ORIGIN + "/knowledge-gaps/" + TICKET),
                        "[Gap title] Knowledge gap assigned to you"));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                "https://{slug}.tsolve.test, acme, https://acme.tsolve.test",
                "http://{slug}.localhost:8080/, acme, http://acme.localhost:8080",
                "NULL, acme, NULL",
                "'', acme, NULL",
                "https://tsolve.test, acme, NULL",
                "https://{slug}.tsolve.test, NULL, NULL",
                "https://{slug}.tsolve.test, ' ', NULL"
            })
    void AC_005_5_buildsSiteOriginFromTemplateAndSlug(String template, String slug, String expected) {
        assertThat(NotificationEmailRenderer.siteOrigin(template, slug)).isEqualTo(expected);
    }

    @Test
    void keylessIssueHasNoLink_AC_005_11_BUG_459() {
        // Stored without an issue key: its target id is the event key, kept out of every link and the subject.
        var keyless = new NotificationTarget(
                NotificationTargetType.ISSUE, "handover:s1:blank", "Deploy fails", null, null, "Ops");
        for (var type : List.of(NotificationType.ISSUE_HANDED_OVER, NotificationType.ISSUE_ACTION_FAILED)) {
            var email = render(type, keyless, "Reason", ORIGIN, JIRA);

            assertThat(buttons(email.bodyHtml())).isEmpty();
            assertThat(email.subject()).isEqualTo("[Deploy fails] " + type.sentence());
            for (String part : List.of(email.bodyHtml(), email.bodyText())) {
                assertThat(part)
                        .contains("Deploy fails", "Ops")
                        .doesNotContain("Open in T-Solve", "Open in Jira", "/browse/", "handover:s1:blank");
            }
        }

        // A keyed Issue keeps both buttons.
        assertThat(buttons(render(NotificationType.ISSUE_HANDED_OVER, issue(), null, ORIGIN, JIRA)
                        .bodyHtml()))
                .containsExactly(
                        "Open in T-Solve -> " + ORIGIN + "/issue-assist/OPS-251",
                        "Open in Jira -> " + JIRA + "/browse/OPS-251");
    }

    @Test
    void throwsWhenEmailTemplateIsUnavailable() {
        assertThatThrownBy(() -> {
                    ClassLoader previous = Thread.currentThread().getContextClassLoader();
                    Thread.currentThread().setContextClassLoader(new ClassLoader(null) {});
                    try {
                        new NotificationEmailRenderer();
                    } finally {
                        Thread.currentThread().setContextClassLoader(previous);
                    }
                })
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Notification email template is unavailable")
                .hasCauseInstanceOf(IOException.class);
    }
}
