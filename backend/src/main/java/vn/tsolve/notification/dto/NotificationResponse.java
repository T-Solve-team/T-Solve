package vn.tsolve.notification.dto;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        NotificationType type,
        NotificationTargetType targetType,
        String targetId,
        String targetTitle,
        String text,
        Instant createdAt,
        Instant readAt,
        String link) {}
