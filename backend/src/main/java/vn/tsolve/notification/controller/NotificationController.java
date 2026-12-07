package vn.tsolve.notification.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.UnreadNotificationCount;
import vn.tsolve.notification.service.NotificationReadService;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "notification")
public class NotificationController {

    private final NotificationReadService notifications;

    public NotificationController(NotificationReadService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "listNotifications", summary = "List your notifications, newest first")
    @ApiResponse(responseCode = "400", description = "MSG06")
    @ApiResponse(responseCode = "401", description = "MSG07")
    public ResponseEntity<PagedModel<NotificationResponse>> listNotifications(
            @AuthenticationPrincipal TSolveUser user,
            @RequestParam(required = false) @Pattern(regexp = "true|false") String unread,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var unreadOnly = Boolean.parseBoolean(unread);
        return ResponseEntity.ok(
                new PagedModel<>(notifications.list(user.id(), unreadOnly, PageRequest.of(page, size))));
    }

    @GetMapping("/unread-count")
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "getUnreadNotificationCount", summary = "Count your unread notifications")
    @ApiResponse(responseCode = "401", description = "MSG07")
    public ResponseEntity<UnreadNotificationCount> getUnreadNotificationCount(
            @AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(notifications.unreadCount(user.id()));
    }

    @PostMapping("/{notificationId}/read")
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "markNotificationRead", summary = "Mark one of your notifications as read")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "404", description = "MSG04")
    public ResponseEntity<Void> markNotificationRead(
            @AuthenticationPrincipal TSolveUser user, @PathVariable UUID notificationId) {
        notifications.markRead(user.id(), notificationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    @PreAuthorize("isAuthenticated()")
    @Operation(operationId = "markAllNotificationsRead", summary = "Mark all your unread notifications as read")
    @ApiResponse(responseCode = "401", description = "MSG07")
    public ResponseEntity<UnreadNotificationCount> markAllNotificationsRead(@AuthenticationPrincipal TSolveUser user) {
        return ResponseEntity.ok(notifications.markAllRead(user.id()));
    }
}
