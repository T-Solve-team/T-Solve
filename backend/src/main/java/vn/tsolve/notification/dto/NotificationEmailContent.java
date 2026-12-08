package vn.tsolve.notification.dto;

import java.time.Instant;

/**
 * Everything a notification email shows: the stored snapshot plus the facts the module reads at delivery time.
 * {@code siteOrigin} and {@code jiraSiteUrl} are null when the Workspace has none; the renderer decides if a Jira site is
 * usable.
 */
public record NotificationEmailContent(
        NotificationType type,
        NotificationTarget target,
        String text,
        String recipientEmail,
        String recipientName,
        Instant createdAt,
        String workspaceName,
        String siteOrigin,
        String jiraSiteUrl) {}
