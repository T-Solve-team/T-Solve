package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.dto.NotificationUnreadChanged;
import vn.tsolve.notification.dto.UnreadNotificationCount;
import vn.tsolve.notification.entity.Notification;
import vn.tsolve.notification.mapper.NotificationMapper;
import vn.tsolve.notification.repository.NotificationRepository;

class NotificationReadServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();

    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final TenantContext tenant = mock(TenantContext.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final NotificationReadServiceImpl service =
            new NotificationReadServiceImpl(repository, mapper, tenant, events);

    @Test
    void AC_003_1_listsMappedPageWithTotalCount() {
        var pageable = PageRequest.of(2, 1);
        var entity = new Notification(
                UUID.randomUUID(),
                ACCOUNT,
                NotificationType.SOLUTION_REJECTED,
                new NotificationTarget(NotificationTargetType.SOLUTION, "sol-1", "Title", null, null, null),
                "Reason",
                null,
                Instant.parse("2026-12-01T10:00:00Z"));
        var mapped = new NotificationResponse(
                entity.getId(),
                entity.getType(),
                NotificationTargetType.SOLUTION,
                "sol-1",
                "Title",
                "Reason",
                entity.getCreatedAt(),
                null,
                "/tickets/sol-1");
        when(repository.findPage(ACCOUNT, true, 1, 2L)).thenReturn(List.of(entity));
        when(repository.count(ACCOUNT, true)).thenReturn(25L);
        when(mapper.toResponse(entity)).thenReturn(mapped);

        var page = service.list(ACCOUNT, true, pageable);

        assertThat(page.getContent()).containsExactly(mapped);
        assertThat(page.getTotalElements()).isEqualTo(25L);
        assertThat(page.getPageable()).isEqualTo(pageable);
        verify(repository).findPage(ACCOUNT, true, 1, 2L);
        verify(repository).count(ACCOUNT, true);
        verify(mapper).toResponse(entity);
    }

    @Test
    void AC_002_1_returnsUnreadCountForAccount() {
        when(repository.count(ACCOUNT, true)).thenReturn(7L);

        assertThat(service.unreadCount(ACCOUNT)).isEqualTo(new UnreadNotificationCount(7L));
        verify(repository).count(ACCOUNT, true);
    }

    @Test
    void AC_002_8_AC_003_5_markReadPublishesUnreadChangeWhenRowUpdated() {
        var notificationId = UUID.randomUUID();
        when(repository.markRead(notificationId, ACCOUNT)).thenReturn(Map.of(ACCOUNT, 1));
        when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE);

        service.markRead(ACCOUNT, notificationId);

        verify(repository, never()).existsFor(any(), any());
        verify(events).publishEvent(new NotificationUnreadChanged(WORKSPACE, Set.of(ACCOUNT)));
    }

    @Test
    void AC_003_5_markReadDoesNothingWhenRowIsAlreadyRead() {
        var notificationId = UUID.randomUUID();
        when(repository.markRead(notificationId, ACCOUNT)).thenReturn(Map.of());
        when(repository.existsFor(notificationId, ACCOUNT)).thenReturn(true);

        service.markRead(ACCOUNT, notificationId);

        verify(repository).existsFor(notificationId, ACCOUNT);
        verifyNoInteractions(events, tenant);
    }

    @Test
    void AC_003_7_markReadThrowsNotFoundWhenRowIsMissingOrForeign() {
        var notificationId = UUID.randomUUID();
        when(repository.markRead(notificationId, ACCOUNT)).thenReturn(Map.of());
        when(repository.existsFor(notificationId, ACCOUNT)).thenReturn(false);

        assertThatThrownBy(() -> service.markRead(ACCOUNT, notificationId))
                .isInstanceOf(NotFoundException.class)
                .extracting(ex -> ((NotFoundException) ex).getCode())
                .isEqualTo("MSG04");
        verifyNoInteractions(events, tenant);
    }

    @Test
    void AC_003_6_markAllReadPublishesChangeAndSumsAffectedCounts() {
        var other = UUID.randomUUID();
        when(repository.markAllRead(ACCOUNT)).thenReturn(Map.of(ACCOUNT, 2, other, 1));
        when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE);

        var result = service.markAllRead(ACCOUNT);

        assertThat(result).isEqualTo(new UnreadNotificationCount(3));
        verify(events).publishEvent(new NotificationUnreadChanged(WORKSPACE, Set.of(ACCOUNT, other)));
    }

    @Test
    void AC_003_6_markAllReadReturnsZeroWithoutPublishingWhenNothingUnread() {
        when(repository.markAllRead(ACCOUNT)).thenReturn(Map.of());

        var result = service.markAllRead(ACCOUNT);

        assertThat(result).isEqualTo(new UnreadNotificationCount(0));
        verifyNoInteractions(events, tenant);
    }
}
