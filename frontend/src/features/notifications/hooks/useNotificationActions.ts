import { useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { useNavigate } from 'react-router';
import {
  getGetUnreadNotificationCountQueryKey,
  getListNotificationsQueryKey,
  useMarkAllNotificationsRead,
  useMarkNotificationRead,
  type Notification,
} from '@/shared/api';
import { hasInAppScreen } from '../components/notification-text';

/** The count and every list (bell and page) are read again after a write. */
function useRefreshNotifications() {
  const queryClient = useQueryClient();
  return useCallback(
    () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: getListNotificationsQueryKey() }),
        queryClient.invalidateQueries({ queryKey: getGetUnreadNotificationCountQueryKey() }),
      ]),
    [queryClient],
  );
}

/** Mark one notification as read (AC-003.5); a failure shows its message through the global handler. */
export function useMarkRead() {
  const refresh = useRefreshNotifications();
  return useMarkNotificationRead({ mutation: { onSettled: refresh } });
}

/** Mark all notifications as read (AC-003.6). */
export function useMarkAllRead() {
  const refresh = useRefreshNotifications();
  return useMarkAllNotificationsRead({ mutation: { onSettled: refresh } });
}

/**
 * Opens a notification: marks it as read when it is unread and goes to its in-app link at once, whether or not the
 * mark succeeds (AC-004.1, AC-004.2). The target screen checks access itself (AC-004.3).
 */
export function useOpenNotification() {
  const navigate = useNavigate();
  const { mutate } = useMarkRead();
  return useCallback(
    (notification: Notification) => {
      if (!hasInAppScreen(notification)) return;
      if (notification.readAt === null) mutate({ notificationId: notification.id });
      void navigate(notification.link);
    },
    [mutate, navigate],
  );
}
