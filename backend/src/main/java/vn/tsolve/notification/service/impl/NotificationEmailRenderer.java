package vn.tsolve.notification.service.impl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;
import vn.tsolve.notification.dto.NotificationEmailContent;
import vn.tsolve.notification.dto.NotificationLinks;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.worker.dto.OutboundEmail;

/**
 * Composes the English HTML and plain-text parts of an action email (STORY-005) in the layout of the former review
 * email. Pure: every fact it shows comes in through {@link NotificationEmailContent}.
 */
public final class NotificationEmailRenderer {

    // WorkingHours stand-in until the Workspace's own time zone is served (spec "Required from other modules").
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
                    "d MMM yyyy, HH:mm '(GMT+7)'", Locale.ENGLISH)
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-zA-Z]+)}}");
    private static final String SLUG = "{slug}";
    private static final String BUTTON_STYLE =
            "display:inline-block;margin:0 8px 8px 0;padding:12px 22px;background:#5577FF;border-radius:8px;"
                    + "font:600 15px/1 Arial,sans-serif;color:#ffffff;text-decoration:none;";

    private final String template;

    public NotificationEmailRenderer() {
        try {
            template = new ClassPathResource("mail/notification-email.html").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Notification email template is unavailable", exception);
        }
    }

    /** The Workspace site origin from {@code TSOLVE_SITE_ORIGIN_TEMPLATE}, or null when it cannot be built (AC-005.5). */
    public static String siteOrigin(String template, String slug) {
        if (template == null || !template.contains(SLUG) || slug == null || slug.isBlank()) {
            return null;
        }
        return stripSlashes(template.replace(SLUG, slug.strip()));
    }

    public OutboundEmail render(NotificationEmailContent content) {
        Presentation view = Presentation.of(content.type());
        List<Button> buttons = buttons(content);
        String keyLine = join(targetKey(content), content.target().projectName());
        String name = hasText(content.recipientName()) ? content.recipientName().strip() : "there";
        String time = TIME.format(content.createdAt());
        String text = hasText(content.text()) ? content.text() : null;
        String workspace = hasText(content.workspaceName()) ? content.workspaceName() : null;
        return new OutboundEmail(
                content.recipientEmail(),
                subject(content, view),
                plain(content, view, buttons, keyLine, name, time, text, workspace),
                html(content, view, buttons, keyLine, name, time, text, workspace));
    }

    private static String subject(NotificationEmailContent content, Presentation view) {
        String bracket = hasText(targetKey(content))
                ? targetKey(content)
                : content.target().title();
        return ("[" + bracket + "] " + view.subjectPhrase).replace('\r', ' ').replace('\n', ' ');
    }

    private String html(
            NotificationEmailContent content,
            Presentation view,
            List<Button> buttons,
            String keyLine,
            String name,
            String time,
            String text,
            String workspace) {
        String selected = section(template, "keyline", !keyLine.isEmpty());
        selected = section(selected, "intro", !view.intro.isEmpty());
        selected = section(selected, "text", text != null);
        selected = section(selected, "buttons", !buttons.isEmpty());
        selected = section(selected, "workspace", workspace != null);
        String buttonLinks = buttons.stream()
                .map(button -> "<a href=\"" + escape(button.url) + "\" style=\"" + BUTTON_STYLE + "\">"
                        + escape(button.label) + "</a>")
                .collect(Collectors.joining("\n      "));
        Map<String, String> values = new LinkedHashMap<>();
        values.put("heading", escape(view.heading));
        values.put("badge", escape(view.badge));
        values.put("badgeBackground", view.badgeBackground);
        values.put("badgeBorder", view.badgeBorder);
        values.put("badgeColor", view.badgeColor);
        values.put("textBorder", view.textBorder);
        values.put("textBackground", view.textBackground);
        values.put("outerPadding", view.outerPadding);
        values.put("greeting", escape("Hi " + name + ","));
        values.put("intro", escape(view.intro));
        values.put("keyLine", escape(keyLine));
        values.put("title", escape(content.target().title()));
        values.put("eventTime", escape(time));
        values.put("textHeading", escape(view.label));
        values.put(
                "text",
                text == null
                        ? ""
                        : escape(text).replace("\r\n", "\n").replace('\r', '\n').replace("\n", "<br>"));
        values.put("buttonLinks", buttonLinks);
        values.put("workspaceName", workspace == null ? "" : escape(workspace));
        Matcher matcher = PLACEHOLDER.matcher(selected);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            // Replace once: stored text containing template syntax must stay literal text.
            matcher.appendReplacement(result, Matcher.quoteReplacement(values.getOrDefault(matcher.group(1), "")));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String plain(
            NotificationEmailContent content,
            Presentation view,
            List<Button> buttons,
            String keyLine,
            String name,
            String time,
            String text,
            String workspace) {
        var out = new StringBuilder("T-Solve\n\n");
        out.append(view.badge).append('\n').append(view.heading).append('\n');
        out.append("Hi ").append(name).append(',');
        if (!view.intro.isEmpty()) {
            out.append(' ').append(view.intro);
        }
        out.append("\n\n");
        if (!keyLine.isEmpty()) {
            out.append(keyLine).append('\n');
        }
        out.append(content.target().title()).append('\n').append(time).append("\n\n");
        if (text != null) {
            out.append(view.label).append('\n').append(text).append("\n\n");
        }
        for (Button button : buttons) {
            out.append(button.label).append(": ").append(button.url).append('\n');
        }
        if (!buttons.isEmpty()) {
            out.append('\n');
        }
        out.append("You got this email because T-Solve has something that needs your action")
                .append(workspace == null ? "" : " in the " + workspace + " workspace")
                .append(".\nThis is an automated message — please do not reply.");
        return out.toString();
    }

    /** The buttons of the table "Targets and links", in order; each only when its link can be built. */
    private static List<Button> buttons(NotificationEmailContent content) {
        var buttons = new ArrayList<Button>();
        String jiraSite = jiraSite(content.jiraSiteUrl());
        boolean review = content.type() == NotificationType.SOLUTION_REJECTED
                || content.type() == NotificationType.SOLUTION_CHANGES_REQUESTED;
        if (review && jiraSite != null && hasText(content.target().jiraIssueKey())) {
            buttons.add(new Button(
                    "Update in Jira", browse(jiraSite, content.target().jiraIssueKey())));
        }
        String origin = hasText(content.siteOrigin()) ? stripSlashes(content.siteOrigin()) : null;
        String path = NotificationLinks.path(content.type(), content.target());
        if (origin != null && path != null) {
            buttons.add(new Button("Open in T-Solve", origin + path));
        }
        // A keyless Issue's target id is its event key, so Jira opens the target key only (AC-005.9, AC-005.11).
        if (content.target().targetType() == NotificationTargetType.ISSUE
                && jiraSite != null
                && hasText(content.target().key())) {
            buttons.add(
                    new Button("Open in Jira", browse(jiraSite, content.target().key())));
        }
        return buttons;
    }

    /** Only an https site gives a link (AC-005.9). */
    private static String jiraSite(String site) {
        if (!hasText(site)) {
            return null;
        }
        String stripped = stripSlashes(site);
        return stripped.startsWith("https://") && stripped.length() > "https://".length() ? stripped : null;
    }

    private static String browse(String site, String issueKey) {
        return site + "/browse/" + UriUtils.encodePathSegment(issueKey.strip(), StandardCharsets.UTF_8);
    }

    /** The Jira issue key of an Issue (null without one, AC-005.11), the source ticket key of a Solution. */
    private static String targetKey(NotificationEmailContent content) {
        return switch (content.target().targetType()) {
            case ISSUE, SOLUTION -> content.target().key();
            default -> null;
        };
    }

    private static String section(String source, String name, boolean keep) {
        return source.replaceAll("(?s)\\{\\{#" + name + "}}(.*?)\\{\\{/" + name + "}}", keep ? "$1" : "");
    }

    private static String join(String key, String project) {
        if (hasText(key) && hasText(project)) {
            return key + " · " + project;
        }
        return hasText(key) ? key : hasText(project) ? project : "";
    }

    private static String stripSlashes(String value) {
        return value.strip().replaceAll("/+$", "");
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private record Button(String label, String url) {}

    /** The wording and colours of one type; the two review types keep the phrases of the former review email. */
    private record Presentation(
            String subjectPhrase,
            String badge,
            String heading,
            String intro,
            String label,
            String badgeBackground,
            String badgeBorder,
            String badgeColor,
            String textBorder,
            String textBackground,
            String outerPadding) {

        static Presentation of(NotificationType type) {
            return switch (type) {
                case SOLUTION_REJECTED ->
                    new Presentation(
                            "Your ticket was rejected",
                            "Rejected",
                            "Your ticket was rejected",
                            "a reviewer has rejected your ticket. The reason is below.",
                            "Rejection reason",
                            "#FFF2F0",
                            "#FFCCC7",
                            "#CF1322",
                            "#FF7875",
                            "#fffafa",
                            "32px");
                case SOLUTION_CHANGES_REQUESTED ->
                    new Presentation(
                            "Changes requested for your ticket",
                            "Changes requested",
                            "Your ticket needs a few changes",
                            "a reviewer asked for changes before your ticket can be approved.",
                            "Review comment",
                            "#FFFBE6",
                            "#FFE58F",
                            "#AD6800",
                            "#FFC53D",
                            "#fffdf5",
                            "40px");
                case JIRA_APP_REMOVED ->
                    new Presentation(
                            type.sentence(),
                            type.sentence(),
                            type.sentence(),
                            "",
                            "What this means",
                            "#FFFBE6",
                            "#FFE58F",
                            "#AD6800",
                            "#FFC53D",
                            "#fffdf5",
                            "40px");
                default ->
                    new Presentation(
                            type.sentence(),
                            type.sentence(),
                            type.sentence(),
                            "",
                            "Reason",
                            "#F0F4FF",
                            "#C7D4FF",
                            "#3050CC",
                            "#8CA2FF",
                            "#f7f9ff",
                            "40px");
            };
        }
    }
}
