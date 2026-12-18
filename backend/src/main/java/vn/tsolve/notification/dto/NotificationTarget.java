package vn.tsolve.notification.dto;

public record NotificationTarget(
        NotificationTargetType targetType,
        String targetId,
        String title,
        String key,
        String jiraIssueKey,
        String projectName) {}
