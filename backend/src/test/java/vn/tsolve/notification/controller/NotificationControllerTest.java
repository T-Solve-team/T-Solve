package vn.tsolve.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.dto.UnreadNotificationCount;
import vn.tsolve.notification.service.NotificationReadService;
import vn.tsolve.notification.service.NotificationStreamService;

class NotificationControllerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final TSolveUser USER = new TSolveUser(UUID.randomUUID(), "u@example.test", "User", Set.of());

    private final NotificationReadService notifications = mock(NotificationReadService.class);
    private final NotificationStreamService stream = mock(NotificationStreamService.class);
    private final SessionStatusService sessions = mock(SessionStatusService.class);
    private final TenantContext tenant = mock(TenantContext.class);
    private final NotificationController controller =
            new NotificationController(notifications, stream, sessions, tenant);

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {"NULL, false, 0, 20", "true, true, 2, 50", "false, false, 1, 10"})
    void AC_003_1_listsNotificationsWithParsedUnreadFlagAndPaging(
            String unreadParam, boolean expectedUnread, int page, int size) {
        var item = new NotificationResponse(
                UUID.randomUUID(),
                NotificationType.SOLUTION_REJECTED,
                NotificationTargetType.SOLUTION,
                "sol-1",
                "Title",
                "Reason",
                Instant.parse("2026-12-01T10:00:00Z"),
                null,
                "/tickets/sol-1");
        var pageable = PageRequest.of(page, size);
        when(notifications.list(USER.id(), expectedUnread, pageable))
                .thenReturn(new PageImpl<>(List.of(item), pageable, 1));

        var response = controller.listNotifications(USER, unreadParam, page, size);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getContent()).containsExactly(item);
        assertThat(response.getBody().getMetadata().number()).isEqualTo(page);
        assertThat(response.getBody().getMetadata().size()).isEqualTo(size);
        verify(notifications).list(USER.id(), expectedUnread, pageable);
    }

    @Test
    void AC_002_1_returnsUnreadNotificationCount() {
        var count = new UnreadNotificationCount(4);
        when(notifications.unreadCount(USER.id())).thenReturn(count);

        var response = controller.getUnreadNotificationCount(USER);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(count);
        verify(notifications).unreadCount(USER.id());
    }

    @Test
    void AC_002_7_subscribesStreamWithBoundWorkspaceAndSessionId() {
        var request = mock(HttpServletRequest.class);
        var emitter = new SseEmitter();
        when(sessions.sessionIdOf(request)).thenReturn(Optional.of("sid-1"));
        when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE);
        when(stream.subscribe(WORKSPACE, USER.id(), "sid-1")).thenReturn(emitter);

        assertThat(controller.streamNotificationUnreadCount(USER, request)).isSameAs(emitter);
        verify(stream).subscribe(WORKSPACE, USER.id(), "sid-1");
    }

    @Test
    void AC_002_6_rejectsStreamWhenRequestHasNoSessionId() {
        var request = mock(HttpServletRequest.class);
        when(sessions.sessionIdOf(request)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.streamNotificationUnreadCount(USER, request))
                .isInstanceOf(InsufficientAuthenticationException.class)
                .hasMessage("A web session is required");
        verifyNoInteractions(stream, tenant);
    }

    @Test
    void AC_003_5_marksSingleNotificationReadWithNoContent() {
        var notificationId = UUID.randomUUID();

        var response = controller.markNotificationRead(USER, notificationId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(response.getBody()).isNull();
        verify(notifications).markRead(USER.id(), notificationId);
    }

    @Test
    void AC_003_6_marksAllNotificationsReadAndReturnsAffectedCount() {
        var affected = new UnreadNotificationCount(3);
        when(notifications.markAllRead(USER.id())).thenReturn(affected);

        var response = controller.markAllNotificationsRead(USER);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isEqualTo(affected);
        verify(notifications).markAllRead(USER.id());
    }
}
