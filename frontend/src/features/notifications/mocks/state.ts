import type { Notification } from '@/shared/api';
import { seedNotifications } from './data';

/** Session-only fixture state of the signed-in Account's notifications; newest first is decided by the handlers. */
export const notificationStore = {
  notifications: seedNotifications(),
};

/** Replaces the fixture rows (tests set their own rows). */
export function setNotifications(rows: Notification[]): void {
  notificationStore.notifications = rows;
}

export function unreadCount(): number {
  return notificationStore.notifications.filter((row) => row.readAt === null).length;
}

export function resetNotificationState(): void {
  notificationStore.notifications = seedNotifications();
}
